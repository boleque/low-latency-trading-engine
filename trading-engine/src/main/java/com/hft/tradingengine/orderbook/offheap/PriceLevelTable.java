package com.hft.tradingengine.orderbook.offheap;

import org.agrona.BufferUtil;
import org.agrona.concurrent.UnsafeBuffer;

import com.hft.tradingengine.orderbook.Side;

/**
 * Price levels in off-heap memory. One level is one slot of 32 bytes, addressed by its number.
 * The slots are not ordered by price. The side is stored as {@link Side#ordinal()}.
 *
 * <p>Slot layout, offsets in bytes:
 * <pre>
 * 0               8               16           20     21        24     25          32
 * +---------------+---------------+------------+------+---------+------+-----------+
 * |     price     |   quantity    | orderCount | side | padding | used |  padding  |
 * |     long      |     long      |    int     | byte |         | byte |           |
 * +---------------+---------------+------------+------+---------+------+-----------+
 * </pre>
 *
 * <p>Address of a field is {@code slot * SLOT_SIZE + offset}. Example with capacity 4, (4 + 1) * 32 = 160 bytes:
 * slots 1 and 3 are used, slot 2 was used and released, slot 4 has never been used.
 * <pre>
 *          price      quantity   orderCount   side      used
 *        +----------+----------+------------+---------+---------+
 * slot 0 |   0..7   |   8..15  |   16..19   |   20    |   24    |  never given out
 *        +----------+----------+------------+---------+---------+
 * slot 1 |  32..39  |  40..47  |   48..51   |   52    |   56    |  used
 *        |   100    |    5     |     2      | 1 (ASK) |    1    |
 *        +----------+----------+------------+---------+---------+
 * slot 2 |  64..71  |  72..79  |   80..83   |   84    |   88    |  released, firstFree = 2
 *        |  stale   |  stale   |   stale    |  stale  |    0    |
 *        +----------+----------+------------+---------+---------+
 * slot 3 |  96..103 | 104..111 |  112..115  |   116   |   120   |  used
 *        |    98    |    3     |     1      | 0 (BID) |    1    |
 *        +----------+----------+------------+---------+---------+
 * slot 4 | 128..135 | 136..143 |  144..147  |   148   |   152   |  never used, nextUnused = 4
 *        |    0     |    0     |     0      |    0    |    0    |
 *        +----------+----------+------------+---------+---------+
 * </pre>
 *
 * <p>A new level takes the released slot {@code firstFree}, and then the next released slot is searched by
 * {@code used == 0}. If there are no released slots, the level takes {@code nextUnused}.
 */
final class PriceLevelTable {

    static final int NULL_SLOT = 0;

    private static final int CACHE_LINE_SIZE = 64;

    private static final int SLOT_SIZE = 32;
    private static final int PRICE = 0; // bytes 0..7
    private static final int QUANTITY = 8; // bytes 8..15
    private static final int ORDER_COUNT = 16; // bytes 16..19
    private static final int SIDE = 20; // byte 20
    private static final int USED = 24; // byte 24

    private final UnsafeBuffer buffer;

    private final int capacity;

    private int firstFree = NULL_SLOT;

    private int nextUnused = NULL_SLOT + 1;

    PriceLevelTable(int capacity) {
        this.capacity = capacity;
        buffer = new UnsafeBuffer(BufferUtil.allocateDirectAligned((capacity + 1) * SLOT_SIZE, CACHE_LINE_SIZE));
    }

    public long price(int slot) {
        return buffer.getLong(slot * SLOT_SIZE + PRICE);
    }

    public long quantity(int slot) {
        return buffer.getLong(slot * SLOT_SIZE + QUANTITY);
    }

    public int orderCount(int slot) {
        return buffer.getInt(slot * SLOT_SIZE + ORDER_COUNT);
    }

    public Side side(int slot) {
        return buffer.getByte(slot * SLOT_SIZE + SIDE) == Side.BID.ordinal() ?  Side.BID : Side.ASK;
    }

    public void addQuantity(int slot, long delta) {
        int index = slot * SLOT_SIZE + QUANTITY;
        long quantity = buffer.getLong(index);
        buffer.putLong(index, quantity + delta);
    }

    public void addOrderCount(int slot, int delta) {
        int index = slot * SLOT_SIZE + ORDER_COUNT;
        int count = buffer.getInt(index);
        buffer.putInt(index, count + delta);
    }

    public int acquire(long price, Side side) {
        int slot = takeFreeSlot();

        int start = slot * SLOT_SIZE;
        buffer.putLong(start + PRICE, price);
        buffer.putLong(start + QUANTITY, 0);
        buffer.putInt(start + ORDER_COUNT, 0);
        buffer.putByte(start + SIDE, (byte) side.ordinal());
        buffer.putByte(start + USED, (byte) 1);

        return slot;
    }

    public void release(int slot) {
        buffer.putByte(slot * SLOT_SIZE + USED, (byte) 0);
        if (firstFree == NULL_SLOT) {
            firstFree = slot;
        }
    }

    /** Releases all the slots. The old data stays in them, it is overwritten when the slots are acquired again. */
    public void clear() {
        firstFree = NULL_SLOT;
        nextUnused = NULL_SLOT + 1;
    }

    private int takeFreeSlot() {
        int slot = 0;
        if (firstFree != NULL_SLOT) {
            slot = firstFree;
            buffer.putByte(slot * SLOT_SIZE + USED, (byte) 1);
            findNextFreeSlot();
        } else if (nextUnused <= capacity) {
            slot = nextUnused;
            buffer.putByte(slot * SLOT_SIZE + USED, (byte) 1);
            nextUnused++;
        } else {
            throw new IllegalStateException("No free price level slots");
        }
        return slot;
    }

    private void findNextFreeSlot() {
        for (int slot = NULL_SLOT + 1; slot < nextUnused; slot++) {
            if (buffer.getByte(slot * SLOT_SIZE + USED) == 0) {
                firstFree = slot;
                return;
            }
        }
        firstFree = NULL_SLOT;
    }
}
