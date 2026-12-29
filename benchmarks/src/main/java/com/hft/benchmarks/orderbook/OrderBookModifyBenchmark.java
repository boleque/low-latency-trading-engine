package com.hft.benchmarks.orderbook;

import java.util.concurrent.TimeUnit;

import org.openjdk.jmh.annotations.Benchmark;
import org.openjdk.jmh.annotations.BenchmarkMode;
import org.openjdk.jmh.annotations.Fork;
import org.openjdk.jmh.annotations.Measurement;
import org.openjdk.jmh.annotations.Mode;
import org.openjdk.jmh.annotations.OutputTimeUnit;
import org.openjdk.jmh.annotations.Param;
import org.openjdk.jmh.annotations.Scope;
import org.openjdk.jmh.annotations.Setup;
import org.openjdk.jmh.annotations.State;
import org.openjdk.jmh.annotations.Warmup;

import com.hft.tradingengine.orderbook.OperationResult;
import com.hft.tradingengine.orderbook.OrderBook;

/** Quantity change of a random order. It finds the order by id, so the price search is not involved. */
@State(Scope.Thread)
@BenchmarkMode(Mode.AverageTime)
@OutputTimeUnit(TimeUnit.NANOSECONDS)
@Warmup(iterations = 5, time = 1)
@Measurement(iterations = 5, time = 1)
@Fork(value = 2, jvmArgsAppend = OrderBookTestData.ADD_OPENS)
public class OrderBookModifyBenchmark {

    private static final int SAMPLES = 1 << 12;
    private static final int LINEAR_SEARCH_LEVELS = 8;

    @Param({"ON_HEAP", "OFF_HEAP"})
    private OrderBookType type;

    @Param({"25", "1000"})
    private int levels;

    private OrderBook orderBook;
    private int[] orderIds;
    private int next;

    @Setup
    public void setUp() {
        orderBook = OrderBookTestData.create(type, levels, LINEAR_SEARCH_LEVELS);
        orderIds = OrderBookTestData.randomLevels(SAMPLES, levels);
        for (int orderId : orderIds) {
            OrderBookTestData.requireApplied(orderBook.modifyOrder(orderId, OrderBookTestData.QUANTITY));
        }
    }

    @Benchmark
    public OperationResult modifyOrder() {
        int sample = next++;
        return orderBook.modifyOrder(orderIds[sample & (SAMPLES - 1)], OrderBookTestData.QUANTITY + (sample & 1));
    }
}
