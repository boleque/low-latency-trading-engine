package com.hft.benchmarks.orderbook;

import java.util.concurrent.TimeUnit;

import org.openjdk.jmh.annotations.Benchmark;
import org.openjdk.jmh.annotations.BenchmarkMode;
import org.openjdk.jmh.annotations.Fork;
import org.openjdk.jmh.annotations.Level;
import org.openjdk.jmh.annotations.Measurement;
import org.openjdk.jmh.annotations.Mode;
import org.openjdk.jmh.annotations.OutputTimeUnit;
import org.openjdk.jmh.annotations.Param;
import org.openjdk.jmh.annotations.Scope;
import org.openjdk.jmh.annotations.Setup;
import org.openjdk.jmh.annotations.State;
import org.openjdk.jmh.annotations.TearDown;
import org.openjdk.jmh.annotations.Warmup;
import org.openjdk.jmh.infra.Blackhole;

import com.hft.tradingengine.orderbook.OrderBook;
import com.hft.tradingengine.orderbook.Side;

/**
 * Which {@code linear-search-levels} is the best for the hybrid price search.
 * Every operation is an add followed by a delete, so the book keeps its size during the measurement.
 */
@State(Scope.Thread)
@BenchmarkMode(Mode.AverageTime)
@OutputTimeUnit(TimeUnit.NANOSECONDS)
@Warmup(iterations = 5, time = 1)
@Measurement(iterations = 5, time = 1)
@Fork(value = 2, jvmArgsAppend = OrderBookTestData.ADD_OPENS)
public class OrderBookPriceSearchBenchmark {

    private static final int SAMPLES = 1 << 12;
    private static final long ORDER_ID = Integer.MAX_VALUE;

    @Param({"ON_HEAP", "OFF_HEAP"})
    private OrderBookType type;

    /**
     * How many levels, starting from the best price, are checked one by one before the binary search of the rest.
     * The linear part is fast for prices near the best one, the binary part limits the cost of deep prices.
     * 0 means binary search only; a value not less than {@code levels} means linear search only.
     * The trading engine uses 8 ({@code order-book.linear-search-levels}).
     */
    @Param({"0", "4", "8", "16", "32"})
    private int linearSearchLevels;

    /** 25 is the book length gateway-in subscribes to. */
    @Param({"25", "1000"})
    private int levels;

    /** Orders arrive at random levels from the best one down to this number of levels. */
    @Param({"1", "5", "25"})
    private int touchedLevels;

    private OrderBook orderBook;
    private long[] existingPrices;
    private long[] newPrices;
    private int next;

    @Setup
    public void setUp() {
        orderBook = OrderBookTestData.create(type, levels, linearSearchLevels);
        existingPrices = new long[SAMPLES];
        newPrices = new long[SAMPLES];
        int[] samples = OrderBookTestData.randomLevels(SAMPLES, touchedLevels);
        for (int i = 0; i < SAMPLES; i++) {
            existingPrices[i] = OrderBookTestData.bidPrice(samples[i]);
            newPrices[i] = existingPrices[i] + OrderBookTestData.LEVEL_STEP / 2;
            checkSample(existingPrices[i]);
            checkSample(newPrices[i]);
        }
    }

    /** One search: the level exists and stays in the book. */
    @Benchmark
    public void existingLevel(Blackhole blackhole) {
        addAndDelete(existingPrices[nextSample()], blackhole);
    }

    /** Three searches (find, insert, remove) and two array shifts: the level is created and removed. */
    @Benchmark
    public void newLevel(Blackhole blackhole) {
        addAndDelete(newPrices[nextSample()], blackhole);
    }

    @TearDown(Level.Iteration)
    public void checkBookIsUnchanged() {
        if (orderBook.getTotalOrderCount() != 2L * levels || orderBook.getDepth(Side.BID) != levels) {
            throw new IllegalStateException("The benchmark has changed the book");
        }
    }

    private void addAndDelete(long price, Blackhole blackhole) {
        blackhole.consume(orderBook.addOrder(ORDER_ID, price, OrderBookTestData.QUANTITY, Side.BID));
        blackhole.consume(orderBook.deleteOrder(ORDER_ID));
    }

    private void checkSample(long price) {
        OrderBookTestData.requireApplied(orderBook.addOrder(ORDER_ID, price, OrderBookTestData.QUANTITY, Side.BID));
        OrderBookTestData.requireApplied(orderBook.deleteOrder(ORDER_ID));
    }

    private int nextSample() {
        return next++ & (SAMPLES - 1);
    }
}
