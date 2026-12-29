package com.hft.tradingengine.orderbook.onheap;

import java.util.ArrayDeque;
import java.util.Arrays;

import com.hft.tradingengine.orderbook.OrderBook;
import com.hft.tradingengine.orderbook.Side;

final class PriceLevels {

    private final Side side;

    private final int linearSearchLevels;

    private long[] prices;

    private PriceLevel[] levels;

    private int size;

    PriceLevels(Side side, int initialCapacity, int linearSearchLevels) {
        this.side = side;
        this.linearSearchLevels = linearSearchLevels;
        this.prices = new long[initialCapacity];
        this.levels = new PriceLevel[initialCapacity];
    }

    /**
     * Returns the level with this price. If there is none, takes a level from the pool and inserts it at the
     * position found by the same search. An empty pool is not an error: a new level is created.
     */
    PriceLevel findOrInsert(long price, ArrayDeque<PriceLevel> pool) {
        int index = indexOf(price);
        if (index >= 0) {
            return levels[index];
        }
        PriceLevel pooled = pool.poll();
        PriceLevel level = (pooled != null ? pooled : new PriceLevel()).init(price);
        insertAt(-(index + 1), level);
        return level;
    }

    private void insertAt(int index, PriceLevel level) {
        ensureCapacity();
        System.arraycopy(prices, index, prices, index + 1, size - index);
        System.arraycopy(levels, index, levels, index + 1, size - index);
        prices[index] = level.price;
        levels[index] = level;
        size++;
    }

    void remove(long price) {
        int index = indexOf(price);
        int tail = size - index - 1;
        System.arraycopy(prices, index + 1, prices, index, tail);
        System.arraycopy(levels, index + 1, levels, index, tail);
        size--;
        levels[size] = null;
    }

    void clear() {
        Arrays.fill(levels, 0, size, null);
        size = 0;
    }

    long bestPrice() {
        return size == 0 ? OrderBook.NULL_PRICE : prices[size - 1];
    }

    int size() {
        return size;
    }

    PriceLevel get(int level) {
        return level >= 0 && level < size ? levels[size - 1 - level] : null;
    }

    /** Index of the price, or {@code -(insertion point + 1)} if it is absent, as in {@link Arrays#binarySearch}. */
    private int indexOf(long price) {
        int linearEnd = Math.max(size - linearSearchLevels, 0);
        int i = size - 1;
        while (i >= linearEnd && isWorse(price, prices[i])) {
            i--;
        }
        if (i >= linearEnd) {
            return prices[i] == price ? i : -(i + 2);
        }

        int low = 0;
        int high = linearEnd - 1;
        while (low <= high) {
            int mid = low + (high - low) / 2;
            long midPrice = prices[mid];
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

    private boolean isWorse(long price, long other) {
        return side == Side.BID ? price < other : price > other;
    }

    private void ensureCapacity() {
        if (size == prices.length) {
            int newCapacity = Math.max(1, size * 2);
            prices = Arrays.copyOf(prices, newCapacity);
            levels = Arrays.copyOf(levels, newCapacity);
        }
    }
}
