package com.hft.tradingengine.orderbook.offheap;

import java.util.HashSet;
import java.util.Set;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;
import org.junit.jupiter.params.provider.ValueSource;

import com.hft.tradingengine.orderbook.Side;

import static com.hft.tradingengine.orderbook.offheap.PriceLevelTable.NULL_SLOT;
import static org.junit.jupiter.api.Assertions.assertAll;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;

public class PriceLevelTableTest {

    private static final int CAPACITY = 4;

    private final PriceLevelTable table = new PriceLevelTable(CAPACITY);

    // price

    @Test
    void priceShouldReturnPriceOfGivenSlot() {
        int first = table.acquire(100, Side.BID);
        int second = table.acquire(200, Side.BID);

        assertEquals(100, table.price(first));
        assertEquals(200, table.price(second));
    }

    @ParameterizedTest
    @ValueSource(longs = {0, -1, Long.MIN_VALUE, Long.MAX_VALUE})
    void priceShouldKeepAnyLong(long price) {
        int slot = table.acquire(price, Side.BID);

        assertEquals(price, table.price(slot));
    }

    // side

    @ParameterizedTest
    @EnumSource(Side.class)
    void sideShouldReturnSideOfLevel(Side side) {
        int slot = table.acquire(100, side);

        assertEquals(side, table.side(slot));
    }

    @Test
    void sideShouldReturnSideOfGivenSlot() {
        int bid = table.acquire(100, Side.BID);
        int ask = table.acquire(200, Side.ASK);

        assertEquals(Side.BID, table.side(bid));
        assertEquals(Side.ASK, table.side(ask));
    }

    // quantity, addQuantity

    @Test
    void quantityShouldBeZeroForNewLevel() {
        int slot = table.acquire(100, Side.BID);

        assertEquals(0, table.quantity(slot));
    }

    @Test
    void addQuantityShouldAccumulateChanges() {
        int slot = table.acquire(100, Side.BID);

        table.addQuantity(slot, 5);
        table.addQuantity(slot, 3);
        table.addQuantity(slot, -2);

        assertEquals(6, table.quantity(slot));
    }

    @Test
    void addQuantityShouldKeepValueThatDoesNotFitIntoInt() {
        int slot = table.acquire(100, Side.BID);

        table.addQuantity(slot, Long.MAX_VALUE);

        assertEquals(Long.MAX_VALUE, table.quantity(slot));
    }

    @Test
    void addQuantityShouldNotChangeAnythingElse() {
        int slot = table.acquire(100, Side.ASK);
        int other = table.acquire(200, Side.BID);

        table.addQuantity(slot, -1);

        assertLevel(slot, 100, Side.ASK, -1, 0);
        assertLevel(other, 200, Side.BID, 0, 0);
    }

    // orderCount, addOrderCount

    @Test
    void orderCountShouldBeZeroForNewLevel() {
        int slot = table.acquire(100, Side.BID);

        assertEquals(0, table.orderCount(slot));
    }

    @Test
    void addOrderCountShouldAccumulateChanges() {
        int slot = table.acquire(100, Side.BID);

        table.addOrderCount(slot, 1);
        table.addOrderCount(slot, 1);
        table.addOrderCount(slot, -1);

        assertEquals(1, table.orderCount(slot));
    }

    /** All bits of -1 are set, so a write of a wrong size or at a wrong offset damages the neighbour field. */
    @Test
    void addOrderCountShouldNotChangeAnythingElse() {
        int slot = table.acquire(100, Side.BID);
        int other = table.acquire(200, Side.ASK);

        table.addOrderCount(slot, -1);

        assertLevel(slot, 100, Side.BID, 0, -1);
        assertLevel(other, 200, Side.ASK, 0, 0);
    }

    // acquire

    @Test
    void acquireShouldGiveOutEverySlotOnce() {
        Set<Integer> slots = new HashSet<>();
        for (int i = 0; i < CAPACITY; i++) {
            slots.add(table.acquire(100 + i, Side.BID));
        }

        assertEquals(CAPACITY, slots.size());
        assertFalse(slots.contains(NULL_SLOT));
    }

    @Test
    void acquireShouldFailWhenAllSlotsAreUsed() {
        for (int i = 0; i < CAPACITY; i++) {
            table.acquire(100 + i, Side.BID);
        }

        assertThrows(IllegalStateException.class, () -> table.acquire(500, Side.BID));
    }

    @Test
    void acquireShouldFailWhenCapacityIsZero() {
        PriceLevelTable empty = new PriceLevelTable(0);

        assertThrows(IllegalStateException.class, () -> empty.acquire(100, Side.BID));
    }

    @Test
    void acquireShouldClearDataOfPreviousLevel() {
        int slot = table.acquire(100, Side.BID);
        table.addQuantity(slot, Long.MAX_VALUE);
        table.addOrderCount(slot, 1);
        table.release(slot);

        int reused = table.acquire(200, Side.ASK);

        assertEquals(slot, reused);
        assertLevel(reused, 200, Side.ASK, 0, 0);
    }

    // release

    @Test
    void releaseShouldMakeSlotAvailableInFullTable() {
        PriceLevelTable single = new PriceLevelTable(1);
        int slot = single.acquire(100, Side.BID);

        single.release(slot);

        assertEquals(slot, single.acquire(200, Side.BID));
        assertThrows(IllegalStateException.class, () -> single.acquire(300, Side.BID));
    }

    @Test
    void releasedSlotsShouldBeAcquiredBeforeUnusedOnes() {
        int first = table.acquire(100, Side.BID);
        int second = table.acquire(200, Side.BID);

        table.release(first);
        table.release(second);

        Set<Integer> reused = Set.of(table.acquire(300, Side.BID), table.acquire(400, Side.BID));
        assertEquals(Set.of(first, second), reused);
    }

    @Test
    void releaseShouldNotChangeOtherLevels() {
        int released = table.acquire(100, Side.BID);
        int other = table.acquire(200, Side.ASK);
        table.addQuantity(other, 5);
        table.addOrderCount(other, 1);

        table.release(released);

        assertLevel(other, 200, Side.ASK, 5, 1);
    }

    @Test
    void releaseShouldNotLoseFreeSlots() {
        int first = table.acquire(100, Side.BID);
        table.acquire(200, Side.BID);
        table.release(first);

        Set<Integer> slots = new HashSet<>();
        for (int i = 0; i < CAPACITY - 1; i++) {
            slots.add(table.acquire(300 + i, Side.BID));
        }

        assertEquals(CAPACITY - 1, slots.size());
        assertThrows(IllegalStateException.class, () -> table.acquire(500, Side.BID));
    }

    // clear

    @Test
    void clearShouldReleaseAllSlots() {
        for (int i = 0; i < CAPACITY; i++) {
            table.addQuantity(table.acquire(100 + i, Side.BID), 5);
        }

        table.clear();

        Set<Integer> slots = new HashSet<>();
        for (int i = 0; i < CAPACITY; i++) {
            int slot = table.acquire(200 + i, Side.ASK);
            slots.add(slot);
            assertLevel(slot, 200 + i, Side.ASK, 0, 0);
        }
        assertEquals(CAPACITY, slots.size());
        assertThrows(IllegalStateException.class, () -> table.acquire(500, Side.BID));
    }

    /** A slot released before the clearing must not be given out twice after it. */
    @Test
    void clearShouldForgetReleasedSlots() {
        table.acquire(100, Side.BID);
        table.release(table.acquire(200, Side.BID));

        table.clear();

        Set<Integer> slots = new HashSet<>();
        for (int i = 0; i < CAPACITY; i++) {
            slots.add(table.acquire(300 + i, Side.BID));
        }
        assertEquals(CAPACITY, slots.size());
    }

    private void assertLevel(int slot, long price, Side side, long quantity, int orderCount) {
        assertAll(
                () -> assertEquals(price, table.price(slot)),
                () -> assertEquals(side, table.side(slot)),
                () -> assertEquals(quantity, table.quantity(slot)),
                () -> assertEquals(orderCount, table.orderCount(slot))
        );
    }
}
