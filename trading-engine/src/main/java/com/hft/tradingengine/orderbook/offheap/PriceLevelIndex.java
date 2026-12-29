package com.hft.tradingengine.orderbook.offheap;

import com.hft.tradingengine.orderbook.OrderBook;
import org.agrona.BufferUtil;
import org.agrona.concurrent.UnsafeBuffer;

import com.hft.tradingengine.orderbook.Side;

/**
 * Prices of one side in off-heap memory, sorted from the worst to the best, without gaps. Each price has the number
 * of its slot in {@link PriceLevelTable}, where the data of the level is.
 *
 * <p>Example for bids, size is 3:
 * <pre>
 * index          0        1        2
 *           +--------+--------+--------+--------+
 * prices    |   98   |   99   |  100   |  free  |   long, address is index * 8
 *           +--------+--------+--------+--------+
 * slots     |   2    |   3    |   1    |  free  |   int, address is index * 4
 *           +--------+--------+--------+--------+
 * level          2        1        0                0 is the best
 * </pre>
 */
final class PriceLevelIndex {

    private static final int CACHE_LINE_SIZE = 64;

    private static final int PRICE_SIZE = Long.BYTES;
    private static final int SLOT_NUMBER_SIZE = Integer.BYTES;

    private final Side side;

    /**
     * How many of the best prices are checked one by one before the binary search in the rest. Most orders arrive near
     * the best price, where one or two checks are enough. The binary search would start from the middle and take more.
     */
    private final int linearSearchLevels;

    /**
     * Prices from the worst to the best
     */
    private final UnsafeBuffer prices;

    /**
     * Numbers of the slots in {@link PriceLevelTable}
     */
    private final UnsafeBuffer slots;

    private int size;

    /** The capacity must not be less than the capacity of the table, then the index is never full before the table. */
    PriceLevelIndex(Side side, int capacity, int linearSearchLevels) {
        this.side = side;
        this.linearSearchLevels = linearSearchLevels;
        prices = new UnsafeBuffer(BufferUtil.allocateDirectAligned(capacity * PRICE_SIZE, CACHE_LINE_SIZE));
        slots = new UnsafeBuffer(BufferUtil.allocateDirectAligned(capacity * SLOT_NUMBER_SIZE, CACHE_LINE_SIZE));
    }

    int size() {
        return size;
    }

    /** Best price, or {@link com.hft.tradingengine.orderbook.OrderBook#NULL_PRICE} if there are no levels. */
    long bestPrice() {
        return size == 0 ? OrderBook.NULL_PRICE : prices.getLong((size - 1) * PRICE_SIZE);
    }

    /** Slot of the level, 0 is the best one. {@link PriceLevelTable#NULL_SLOT} if there is no such level. */
    int slot(int level) {
        if (level < 0 || level >= size) {
            return PriceLevelTable.NULL_SLOT;
        }
        int position = size - 1 - level;
        return slots.getInt(position * SLOT_NUMBER_SIZE);
    }

    /** Slot of the level with this price. If there is none, acquires a slot in the table and inserts the price. */
    int findOrInsert(long price, PriceLevelTable table) {
        int index = indexOf(price);
        if (index >= 0) {
            return slots.getInt(index * SLOT_NUMBER_SIZE);
        }
        int slot = table.acquire(price, side);
        insertAt(-(index + 1), price, slot);
        return slot;
    }

    /** Removes the price, it must be present. The slot is not released, it is up to the caller. */
    void remove(long price) {
        int index = indexOf(price);
        // number of levels to move: all after the removed one
        int tail = size - index - 1;
        // move them one position to the left, over the removed one
        prices.putBytes(index * PRICE_SIZE, prices, (index + 1) * PRICE_SIZE, tail * PRICE_SIZE);
        slots.putBytes(index * SLOT_NUMBER_SIZE, slots, (index + 1) * SLOT_NUMBER_SIZE, tail * SLOT_NUMBER_SIZE);
        size--;
    }

    /** Removes all the prices. The slots are not released, it is up to the caller. */
    void clear() {
        // the old values stay in the buffers, but nothing is read after the size
        size = 0;
    }

    /**
     * Searches for the price: first one by one from the best price, then by the binary search in the rest.
     *
     * <p>One number answers two questions, whether the price is present and where it is:
     * <ul>
     * <li>0 or more: the price is present, this is its index;
     * <li>negative: the price is absent, the result is {@code -(insertion point + 1)}, where the insertion point is
     * the index at which the price has to be inserted. To get it back: {@code -(result + 1)}.
     * </ul>
     *
     * <p>1 is added because -0 is equal to 0: without it "insert at 0" would look the same as "found at 0".
     *
     * <p>Example for bids [98, 100, 101]: 100 gives 1, 99 gives -2 (insert at 1), 97 gives -1 (insert at 0).
     */
    private int indexOf(long price) {
        // stage 1: from best price to left, while searchable worse current price
        int linearEnd = Math.max(size - linearSearchLevels, 0);
        int i = size - 1;
        while (i >= linearEnd && isWorse(price, prices.getLong(i * PRICE_SIZE))) {
            i--;
        }
        if (i >= linearEnd) {
            // stop: found, or the price at right from i
            return prices.getLong(i * PRICE_SIZE) == price ? i : -(i + 2);
        }
        // stage 2: binary search in the rest, [0, linearEnd)
        int low = 0;
        int high = linearEnd - 1;
        while (low <= high) {
            int mid = low + (high - low) / 2;
            long midPrice = prices.getLong(mid * PRICE_SIZE);
            if (midPrice == price) {
                return mid;
            }
            if (isWorse(midPrice, price)) {
                low = mid + 1;
            } else {
                high = mid - 1;
            }
        }
        return -(low + 1);
    }

    /**
     * Whether the price is worse than the other one, so its place is to the left of it. Equal prices are not worse.
     * For bids the lower price is worse: a buyer who pays less. For asks the higher one: a seller who wants more.
     */
    private boolean isWorse(long price, long other) {
        return side == Side.BID ? price < other : price > other;
    }

    /** Inserts the price and its slot at this index, the levels from this index on move one position to the right. */
    private void insertAt(int index, long price, int slot) {
        // number of levels to move: from the index to the last one
        int tail = size - index;
        // move the prices 1 position to the right: (to, source buffer, from, length), all in bytes
        prices.putBytes((index + 1) * PRICE_SIZE, prices, index * PRICE_SIZE, tail * PRICE_SIZE);
        // move the slot numbers the same way, so both buffers have the same level at the same index
        slots.putBytes((index + 1) * SLOT_NUMBER_SIZE, slots, index * SLOT_NUMBER_SIZE, tail * SLOT_NUMBER_SIZE);

        // write the new price in the free position
        prices.putLong(index * PRICE_SIZE, price);
        // write the number of its slot in PriceLevelTable at the same index
        slots.putInt(index * SLOT_NUMBER_SIZE, slot);
        size++;
    }
}
