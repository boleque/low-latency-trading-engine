package com.hft.tradingengine.orderbook.offheap;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Random;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;
import org.junit.jupiter.params.provider.ValueSource;

import com.hft.tradingengine.orderbook.Side;

import static com.hft.tradingengine.orderbook.OrderBook.NULL_PRICE;
import static com.hft.tradingengine.orderbook.offheap.PriceLevelTable.NULL_SLOT;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

public class PriceLevelIndexTest {

    private static final int CAPACITY = 4;
    private static final int LINEAR_SEARCH_LEVELS = 2;

    private final PriceLevelTable table = new PriceLevelTable(CAPACITY);
    private final PriceLevelIndex bids = new PriceLevelIndex(Side.BID, CAPACITY, LINEAR_SEARCH_LEVELS);
    private final PriceLevelIndex asks = new PriceLevelIndex(Side.ASK, CAPACITY, LINEAR_SEARCH_LEVELS);

    // size

    @Test
    void sizeShouldCountLevels() {
        assertEquals(0, bids.size());

        insert(bids, 100, 200);

        assertEquals(2, bids.size());
    }

    // bestPrice

    @ParameterizedTest
    @EnumSource(Side.class)
    void bestPriceShouldBeNullPriceWhenEmpty(Side side) {
        assertEquals(NULL_PRICE, index(side).bestPrice());
    }

    @Test
    void bestPriceShouldBeHighestForBids() {
        insert(bids, 200, 300, 100);

        assertEquals(300, bids.bestPrice());
    }

    @Test
    void bestPriceShouldBeLowestForAsks() {
        insert(asks, 200, 300, 100);

        assertEquals(100, asks.bestPrice());
    }

    // slot

    @Test
    void slotShouldReturnLevelsFromBestToWorst() {
        insert(bids, 200, 100, 300);
        assertEquals(List.of(300L, 200L, 100L), pricesOf(bids, table));
    }

    @Test
    void slotShouldReturnAsksFromLowestToHighest() {
        insert(asks, 200, 100, 300);
        assertEquals(List.of(100L, 200L, 300L), pricesOf(asks, table));
    }

    @ParameterizedTest
    @ValueSource(ints = {-1, 2, CAPACITY, Integer.MAX_VALUE, Integer.MIN_VALUE})
    void slotShouldBeNullSlotWhenThereIsNoSuchLevel(int level) {
        insert(bids, 100, 200);

        assertEquals(NULL_SLOT, bids.slot(level));
    }

    @Test
    void slotShouldBeNullSlotWhenEmpty() {
        assertEquals(NULL_SLOT, bids.slot(0));
    }

    // findOrInsert

    @ParameterizedTest
    @EnumSource(Side.class)
    void findOrInsertShouldCreateLevelWithPriceAndSide(Side side) {
        int slot = index(side).findOrInsert(100, table);

        assertEquals(100, table.price(slot));
        assertEquals(side, table.side(slot));
        assertEquals(slot, index(side).slot(0));
    }

    @Test
    void findOrInsertShouldReturnSameSlotForExistingPrice() {
        int worst = bids.findOrInsert(100, table);
        int middle = bids.findOrInsert(200, table);
        int best = bids.findOrInsert(300, table);

        assertEquals(worst, bids.findOrInsert(100, table));
        assertEquals(middle, bids.findOrInsert(200, table));
        assertEquals(best, bids.findOrInsert(300, table));
        assertEquals(3, bids.size());
    }

    @Test
    void findOrInsertShouldNotMoveLevelsToOtherSlots() {
        int first = bids.findOrInsert(200, table);
        int second = bids.findOrInsert(100, table);
        int third = bids.findOrInsert(150, table);

        assertEquals(first, bids.slot(0));
        assertEquals(third, bids.slot(1));
        assertEquals(second, bids.slot(2));
    }

    @Test
    void findOrInsertShouldOrderNegativeAndExtremePrices() {
        insert(bids, 0, Long.MAX_VALUE, -5, Long.MIN_VALUE + 1);

        assertEquals(List.of(Long.MAX_VALUE, 0L, -5L, Long.MIN_VALUE + 1), pricesOf(bids, table));
    }

    @Test
    void findOrInsertShouldKeepIndexUnchangedWhenTableIsFull() {
        insert(bids, 100, 200, 300, 400);

        assertThrows(IllegalStateException.class, () -> bids.findOrInsert(250, table));

        assertEquals(List.of(400L, 300L, 200L, 100L), pricesOf(bids, table));
    }

    @Test
    void findOrInsertShouldFindExistingPriceWhenTableIsFull() {
        insert(bids, 100, 200, 300, 400);

        assertEquals(200, table.price(bids.findOrInsert(200, table)));
    }

    /** 0 is the binary search only, 200 is the linear search only, the others are both. */
    @ParameterizedTest
    @ValueSource(ints = {0, 1, 8, 199, 200, 1000})
    void findOrInsertShouldWorkWithAnyNumberOfLinearSearchLevels(int linearSearchLevels) {
        int levels = 200;
        for (Side side : Side.values()) {
            PriceLevelTable bigTable = new PriceLevelTable(levels);
            PriceLevelIndex index = new PriceLevelIndex(side, levels, linearSearchLevels);
            List<Long> prices = new ArrayList<>();
            for (int i = 0; i < levels; i++) {
                prices.add(10L * i);
            }
            Collections.shuffle(prices, new Random(42));

            prices.forEach(price -> index.findOrInsert(price, bigTable));
            for (long price : prices) {
                assertEquals(price, bigTable.price(index.findOrInsert(price, bigTable)));
            }

            assertEquals(levels, index.size());
            prices.sort(side == Side.BID ? Collections.reverseOrder() : null);
            assertEquals(prices, pricesOf(index, bigTable));
        }
    }

    // remove

    @Test
    void removeShouldRemoveBestLevel() {
        insert(bids, 100, 200, 300);

        bids.remove(300);

        assertEquals(200, bids.bestPrice());
        assertEquals(List.of(200L, 100L), pricesOf(bids, table));
    }

    @Test
    void removeShouldRemoveMiddleLevel() {
        insert(bids, 100, 200, 300);

        bids.remove(200);

        assertEquals(List.of(300L, 100L), pricesOf(bids, table));
    }

    @Test
    void removeShouldRemoveWorstLevelOfFullIndex() {
        insert(asks, 100, 200, 300, 400);

        asks.remove(400);

        assertEquals(List.of(100L, 200L, 300L), pricesOf(asks, table));
    }

    @Test
    void removeShouldRemoveOnlyLevel() {
        insert(bids, 100);

        bids.remove(100);

        assertEquals(0, bids.size());
        assertEquals(NULL_PRICE, bids.bestPrice());
        assertEquals(NULL_SLOT, bids.slot(0));
    }

    @Test
    void removeShouldAllowToInsertPriceAgain() {
        insert(bids, 100, 200);
        table.release(bids.slot(1));
        bids.remove(100);

        bids.findOrInsert(100, table);

        assertEquals(List.of(200L, 100L), pricesOf(bids, table));
    }

    // clear

    @Test
    void clearShouldRemoveAllLevels() {
        insert(bids, 100, 200);

        bids.clear();

        assertEquals(0, bids.size());
        assertEquals(NULL_PRICE, bids.bestPrice());
        assertEquals(NULL_SLOT, bids.slot(0));
    }

    @Test
    void clearShouldAllowToInsertAgain() {
        insert(bids, 100, 200);
        bids.clear();

        insert(bids, 50, 70);

        assertEquals(List.of(70L, 50L), pricesOf(bids, table));
    }

    // both sides

    @Test
    void sidesShouldBeIndependentInSharedTable() {
        insert(bids, 100, 90);
        insert(asks, 110, 120);

        bids.remove(100);

        assertEquals(List.of(90L), pricesOf(bids, table));
        assertEquals(List.of(110L, 120L), pricesOf(asks, table));
    }

    private PriceLevelIndex index(Side side) {
        return side == Side.BID ? bids : asks;
    }

    private void insert(PriceLevelIndex index, long... prices) {
        for (long price : prices) {
            index.findOrInsert(price, table);
        }
    }

    /** Prices from the best to the worst, read from the table through the slots of the index. */
    private static List<Long> pricesOf(PriceLevelIndex index, PriceLevelTable table) {
        List<Long> prices = new ArrayList<>();
        for (int level = 0; level < index.size(); level++) {
            prices.add(table.price(index.slot(level)));
        }
        return prices;
    }
}
