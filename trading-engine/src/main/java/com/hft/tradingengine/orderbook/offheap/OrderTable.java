package com.hft.tradingengine.orderbook.offheap;

import org.agrona.BitUtil;
import org.agrona.BufferUtil;
import org.agrona.concurrent.UnsafeBuffer;

/**
 * Orders in off-heap memory. It is a hash table: the hash of the id is the number of the cell where the
 * order has to be. If the cell is taken by another order, the next one is tried, after the last cell goes the first.
 *
 * <p>Cell layout, offsets in bytes:
 * <pre>
 * 0               8               16           20                      32
 * +---------------+---------------+------------+-----------------------+
 * |    orderId    |   quantity    | levelSlot  |        padding        |
 * |     long      |     long      |    int     |                       |
 * +---------------+---------------+------------+-----------------------+
 * </pre>
 *
 * <p>levelSlot is the number of the slot in {@link PriceLevelTable}. {@link PriceLevelTable#NULL_SLOT} means that
 * the cell is empty, so new memory filled with zeros is an empty table.
 *
 * <p>Example with 8 cells, orders 10, 20 and 30 have the same hash 2:
 * <pre>
 * cell       0     1     2     3     4     5     6     7
 *         +-----+-----+-----+-----+-----+-----+-----+-----+
 * orderId |     |     | 10  | 20  | 30  |     |     |     |
 *         +-----+-----+-----+-----+-----+-----+-----+-----+
 *
 * find(30): cell 2 is not 30, cell 3 is not 30, cell 4 is 30
 * find(40), the hash is 3: cell 3 is not 40, cell 4 is not 40, cell 5 is empty, so there is no such order
 * </pre>
 *
 * <p>The number of a cell is valid only until the next {@link #remove}, which may move orders to other cells.
 */
final class OrderTable {

    static final int NOT_FOUND = -1;

    private static final int CACHE_LINE_SIZE = 64;

    private static final int CELL_SIZE = 32;
    private static final int ORDER_ID = 0; // bytes 0..7
    private static final int QUANTITY = 8; // bytes 8..15
    private static final int LEVEL_SLOT = 16; // bytes 16..19

    /** Its high bits are used as the hash. Ids that go one after another get to different parts of the table. */
    private static final long HASH_MULTIPLIER = 0x9E3779B97F4A7C15L;

    private final UnsafeBuffer buffer;

    /** Maximum number of orders. There are at least twice as many cells, so an empty cell is always near. */
    private final int capacity;

    /** Number of cells - 1. The number of cells is a power of two, so {@code (cell + 1) & mask} is 0 after the last. */
    private final int mask;

    private final int hashShift;

    private int size;

    OrderTable(int capacity) {
        this.capacity = capacity;
        int cells = BitUtil.findNextPositivePowerOfTwo(Math.max(2 * capacity, 2));
        mask = cells - 1;
        hashShift = Long.numberOfLeadingZeros(mask);
        buffer = new UnsafeBuffer(BufferUtil.allocateDirectAligned(cells * CELL_SIZE, CACHE_LINE_SIZE));
    }

    int size() {
        return size;
    }

    long quantity(int cell) {
        return buffer.getLong(cell * CELL_SIZE + QUANTITY);
    }

    int levelSlot(int cell) {
        return buffer.getInt(cell * CELL_SIZE + LEVEL_SLOT);
    }

    void setQuantity(int cell, long quantity) {
        buffer.putLong(cell * CELL_SIZE + QUANTITY, quantity);
    }

    /** Cell of the order, or {@link #NOT_FOUND}. */
    int find(long orderId) {
        int cell = hash(orderId);
        // the id is not compared in an empty cell: there may be the id of a removed order
        while (!isEmpty(cell)) {
            if (orderId(cell) == orderId) {
                return cell;
            }
            cell = (cell + 1) & mask;
        }
        return NOT_FOUND;
    }

    /** Adds the order, there must be no order with this id. */
    void insert(long orderId, long quantity, int levelSlot) {
        if (size == capacity) {
            throw new IllegalStateException("No free order cells");
        }
        int cell = hash(orderId);
        while (!isEmpty(cell)) {
            cell = (cell + 1) & mask;
        }
        int start = cell * CELL_SIZE;
        buffer.putLong(start + ORDER_ID, orderId);
        buffer.putLong(start + QUANTITY, quantity);
        // the level slot is never NULL_SLOT, so the cell is not empty any more
        buffer.putInt(start + LEVEL_SLOT, levelSlot);
        size++;
    }

    /**
     * Removes the order in this cell. Implements backward shift deletion.
     *
     * <p>Example, 10, 20 and 30 have the hash 2: [10, 20, 30] without 10 becomes [20, 30, empty].
     */
    void remove(int cell) {
        int hole = cell;
        int next = (cell + 1) & mask;
        while (!isEmpty(next)) {
            // cells from the place where the search of this order starts to its cell, and from the hole to its cell
            int distanceFromHash = (next - hash(orderId(next))) & mask;
            int distanceFromHole = (next - hole) & mask;
            // the search passes through the hole, so the order can be moved there
            if (distanceFromHash >= distanceFromHole) {
                buffer.putBytes(hole * CELL_SIZE, buffer, next * CELL_SIZE, CELL_SIZE);
                hole = next;
            }
            next = (next + 1) & mask;
        }
        buffer.putInt(hole * CELL_SIZE + LEVEL_SLOT, PriceLevelTable.NULL_SLOT);
        size--;
    }

    void clear() {
        // unlike in PriceLevelIndex, the size is not enough: a cell is empty only if its level slot is zero
        buffer.setMemory(0, buffer.capacity(), (byte) 0);
        size = 0;
    }

    public int hash(long orderId) {
        return (int) ((orderId * HASH_MULTIPLIER) >>> hashShift);
    }

    private long orderId(int cell) {
        return buffer.getLong(cell * CELL_SIZE + ORDER_ID);
    }

    private boolean isEmpty(int cell) {
        return buffer.getInt(cell * CELL_SIZE + LEVEL_SLOT) == PriceLevelTable.NULL_SLOT;
    }
}
