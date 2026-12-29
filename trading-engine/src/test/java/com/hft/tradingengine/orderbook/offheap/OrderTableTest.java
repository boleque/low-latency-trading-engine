package com.hft.tradingengine.orderbook.offheap;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Random;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

import static com.hft.tradingengine.orderbook.offheap.OrderTable.NOT_FOUND;
import static org.junit.jupiter.api.Assertions.assertAll;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

public class OrderTableTest {

    private static final int CAPACITY = 4;
    /** Twice the capacity, it is already a power of two. */
    private static final int LAST_CELL = 2 * CAPACITY - 1;

    private final OrderTable table = new OrderTable(CAPACITY);

    // size

    @Test
    void sizeShouldCountOrders() {
        assertEquals(0, table.size());

        table.insert(1, 10, 1);
        table.insert(2, 20, 1);
        assertEquals(2, table.size());

        table.remove(table.find(1));
        assertEquals(1, table.size());
    }

    // find

    @Test
    void findShouldReturnNotFoundWhenEmpty() {
        assertEquals(NOT_FOUND, table.find(1));
    }

    /** All bytes of an empty cell are 0, but it is not the order 0. */
    @Test
    void findShouldNotTakeEmptyCellForOrderZero() {
        assertEquals(NOT_FOUND, table.find(0));
    }

    @Test
    void findShouldReturnNotFoundForUnknownOrder() {
        table.insert(1, 10, 1);

        assertEquals(NOT_FOUND, table.find(2));
    }

    @Test
    void findShouldFindOrdersWithSameHash() {
        long[] ids = idsWithHash(3, 3);
        insertAll(ids);

        assertOrders(ids);
    }

    @Test
    void findShouldReturnNotFoundForUnknownOrderWithSameHash() {
        long[] ids = idsWithHash(3, 3);
        table.insert(ids[0], 10, 1);
        table.insert(ids[1], 20, 2);

        assertEquals(NOT_FOUND, table.find(ids[2]));
    }

    @Test
    void findShouldContinueFromFirstCellAfterLastOne() {
        long[] ids = idsWithHash(LAST_CELL, 3);
        insertAll(ids);

        assertOrders(ids);
    }

    // insert

    @ParameterizedTest
    @ValueSource(longs = {0, 1, -1, Long.MIN_VALUE, Long.MAX_VALUE})
    void insertShouldAcceptAnyOrderId(long orderId) {
        table.insert(orderId, 10, 3);

        assertOrder(orderId, 10, 3);
    }

    @Test
    void insertShouldKeepValuesOfEachOrder() {
        table.insert(1, Long.MAX_VALUE, Integer.MAX_VALUE);
        table.insert(2, 20, 2);

        assertOrder(1, Long.MAX_VALUE, Integer.MAX_VALUE);
        assertOrder(2, 20, 2);
    }

    @Test
    void insertShouldFailWhenTableIsFull() {
        long[] ids = {1, 2, 3, 4};
        insertAll(ids);

        assertThrows(IllegalStateException.class, () -> table.insert(5, 50, 5));

        assertEquals(CAPACITY, table.size());
        assertEquals(NOT_FOUND, table.find(5));
        assertOrders(ids);
    }

    @Test
    void insertShouldFailWhenCapacityIsZero() {
        OrderTable empty = new OrderTable(0);

        assertEquals(NOT_FOUND, empty.find(1));
        assertThrows(IllegalStateException.class, () -> empty.insert(1, 10, 1));
    }

    // setQuantity

    @Test
    void setQuantityShouldChangeOnlyQuantityOfGivenOrder() {
        table.insert(1, 10, 1);
        table.insert(2, 20, 2);

        table.setQuantity(table.find(1), Long.MAX_VALUE);

        assertOrder(1, Long.MAX_VALUE, 1);
        assertOrder(2, 20, 2);
    }

    // remove

    @Test
    void removeShouldRemoveOnlyOrder() {
        table.insert(1, 10, 1);

        table.remove(table.find(1));

        assertEquals(NOT_FOUND, table.find(1));
        assertEquals(0, table.size());
    }

    @Test
    void removeShouldAllowToInsertSameOrderAgain() {
        table.insert(1, 10, 1);
        table.remove(table.find(1));

        table.insert(1, 20, 2);

        assertOrder(1, 20, 2);
    }

    @ParameterizedTest
    @ValueSource(ints = {0, 1, 2, 3})
    void removeShouldKeepOtherOrdersWithSameHash(int removed) {
        assertOthersAreKeptAfterRemoval(idsWithHash(3, 4), removed);
    }

    @ParameterizedTest
    @ValueSource(ints = {0, 1, 2, 3})
    void removeShouldKeepOtherOrdersAroundLastCell(int removed) {
        assertOthersAreKeptAfterRemoval(idsWithHash(LAST_CELL - 1, 4), removed);
    }

    /** The second order is in its own cell. If it is moved to the hole before it, the search does not find it. */
    @Test
    void removeShouldNotMoveOrderBeforeItsHash() {
        long first = idsWithHash(3, 1)[0];
        long second = idsWithHash(4, 1)[0];
        table.insert(first, 10, 1);
        table.insert(second, 20, 2);

        table.remove(table.find(first));

        assertOrder(second, 20, 2);
        assertEquals(4, table.find(second));
    }

    /** Random operations are repeated on a HashMap, there are always many orders, so collisions are frequent. */
    @Test
    void removeShouldNotLoseOrdersAfterManyRandomOperations() {
        int capacity = 64;
        OrderTable randomTable = new OrderTable(capacity);
        Map<Long, Long> quantities = new HashMap<>();
        Random random = new Random(42);

        for (int step = 0; step < 20_000; step++) {
            long orderId = random.nextInt(2 * capacity);
            if (quantities.containsKey(orderId)) {
                randomTable.remove(randomTable.find(orderId));
                quantities.remove(orderId);
            } else if (quantities.size() < capacity) {
                randomTable.insert(orderId, step, 1);
                quantities.put(orderId, (long) step);
            }

            assertEquals(quantities.size(), randomTable.size());
            for (long id = 0; id < 2 * capacity; id++) {
                int cell = randomTable.find(id);
                Long expected = quantities.get(id);
                assertEquals(expected, cell == NOT_FOUND ? null : (Long) randomTable.quantity(cell));
            }
        }
    }

    // clear

    @Test
    void clearShouldRemoveAllOrders() {
        insertAll(1, 2, 3, 4);

        table.clear();

        assertEquals(0, table.size());
        for (long id = 1; id <= 4; id++) {
            assertEquals(NOT_FOUND, table.find(id));
        }
    }

    @Test
    void clearShouldAllowToFillTableAgain() {
        insertAll(1, 2, 3, 4);
        table.clear();

        insertAll(5, 6, 7, 8);

        assertOrders(5, 6, 7, 8);
    }

    private void assertOthersAreKeptAfterRemoval(long[] ids, int removed) {
        insertAll(ids);

        table.remove(table.find(ids[removed]));

        assertEquals(NOT_FOUND, table.find(ids[removed]));
        assertEquals(ids.length - 1, table.size());
        for (int i = 0; i < ids.length; i++) {
            if (i != removed) {
                assertOrder(ids[i], quantityOf(i), levelSlotOf(i));
            }
        }
    }

    /** Different order ids, the search of which starts from the same cell. */
    private long[] idsWithHash(int cell, int count) {
        List<Long> ids = new ArrayList<>();
        for (long id = 1; ids.size() < count; id++) {
            if (table.hash(id) == cell) {
                ids.add(id);
            }
        }
        return ids.stream().mapToLong(Long::longValue).toArray();
    }

    private void insertAll(long... ids) {
        for (int i = 0; i < ids.length; i++) {
            table.insert(ids[i], quantityOf(i), levelSlotOf(i));
        }
    }

    private void assertOrders(long... ids) {
        for (int i = 0; i < ids.length; i++) {
            assertOrder(ids[i], quantityOf(i), levelSlotOf(i));
        }
    }

    private static long quantityOf(int i) {
        return 10L * (i + 1);
    }

    private static int levelSlotOf(int i) {
        return i + 1;
    }

    private void assertOrder(long orderId, long quantity, int levelSlot) {
        int cell = table.find(orderId);
        assertNotEquals(NOT_FOUND, cell, "order is not found: " + orderId);
        assertAll(
                () -> assertEquals(quantity, table.quantity(cell)),
                () -> assertEquals(levelSlot, table.levelSlot(cell))
        );
    }
}
