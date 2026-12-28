package com.hft.benchmarks.orderbook;

import java.util.Random;

import com.hft.tradingengine.orderbook.OnHeapOrderBook;
import com.hft.tradingengine.orderbook.OperationResult;
import com.hft.tradingengine.orderbook.OrderBook;
import com.hft.tradingengine.orderbook.Side;

/** Books and random samples shared by the order book benchmarks. */
final class OrderBooks {

    static final long QUANTITY = 100_000_000L;
    /** Distance between neighbour price levels; the price in the middle is free for a new level. */
    static final long LEVEL_STEP = 200_000_000L;

    private static final long BEST_BID = 50_000L * LEVEL_STEP;
    private static final long SEED = 42;

    private OrderBooks() {
    }

    /** Book with one order per level on both sides; order {@code i} is the bid at level {@code i}, 0 is the best. */
    static OrderBook create(int levels, int linearSearchLevels) {
        OrderBook orderBook = new OnHeapOrderBook(4 * levels, 4 * levels, linearSearchLevels);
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
