package com.hft.benchmarks.orderbook;

import java.util.Random;

import com.hft.tradingengine.orderbook.OperationResult;
import com.hft.tradingengine.orderbook.OrderBook;
import com.hft.tradingengine.orderbook.Side;

/** Books and random samples shared by the order book benchmarks. */
final class OrderBookTestData {

    /** Agrona buffers of the off-heap book need it. It is set for both books, so their JVMs are the same. */
    static final String ADD_OPENS = "--add-opens=java.base/jdk.internal.misc=ALL-UNNAMED";

    /** Prices and quantities are stored as integers scaled by 10^8: 1.0 is 100_000_000. */
    private static final long SCALE = 100_000_000L;

    /** Size of one order in the base currency: 1.0 BTC for BTC/USD. */
    static final long QUANTITY = 1 * SCALE;
    /** Price difference between neighbour levels: 2.0 USD, so there is room for a new level in the middle. */
    static final long LEVEL_STEP = 2 * SCALE;

    /** Highest buy price in the book: 100 000 USD. */
    private static final long BEST_BID = 100_000 * SCALE;
    private static final long SEED = 42;

    private OrderBookTestData() {
    }

    /** Book with one order per level on both sides; order {@code i} is the bid at level {@code i}, 0 is the best. */
    static OrderBook create(OrderBookType type, int levels, int linearSearchLevels) {
        // Twice as many orders and levels as the book holds, so nothing is allocated during the measurement.
        int capacity = 2 * (2 * levels);
        OrderBook orderBook = type.create(capacity, capacity, linearSearchLevels);
        for (int level = 0; level < levels; level++) {
            requireApplied(orderBook.addOrder(level, bidPrice(level), QUANTITY, Side.BID));
            requireApplied(orderBook.addOrder(
                    levels + level, BEST_BID + (level + 1) * LEVEL_STEP, QUANTITY, Side.ASK));
        }
        return orderBook;
    }

    static long bidPrice(int level) {
        return BEST_BID - level * LEVEL_STEP;
    }

    /** Random levels in [0, bound): with a constant level the branch predictor would learn the whole search. */
    static int[] randomLevels(int count, int bound) {
        return new Random(SEED).ints(count, 0, bound).toArray();
    }

    static void requireApplied(OperationResult result) {
        if (result != OperationResult.APPLIED) {
            throw new IllegalStateException("Order book operation is not applied: " + result);
        }
    }
}
