package com.hft.tradingengine.metrics;

import java.util.Objects;
import java.util.concurrent.atomic.AtomicInteger;

import io.micrometer.core.instrument.Counter;
import io.micrometer.core.instrument.Gauge;
import io.micrometer.core.instrument.MeterRegistry;
import org.agrona.collections.Long2ObjectHashMap;

import com.hft.tradingengine.strategy.Direction;

public final class EngineMetrics {

    private final MeterRegistry registry;

    private final Long2ObjectHashMap<AtomicInteger> bookLiveByInstrumentId = new Long2ObjectHashMap<>();
    private final Long2ObjectHashMap<Counter> buySignalsByInstrumentId = new Long2ObjectHashMap<>();
    private final Long2ObjectHashMap<Counter> sellSignalsByInstrumentId = new Long2ObjectHashMap<>();

    public EngineMetrics(MeterRegistry registry, long[] instrumentIds) {
        this.registry = Objects.requireNonNull(registry, "registry");
        for (long instrumentId : instrumentIds) {
            registerBook(instrumentId);
            buySignalsByInstrumentId.put(instrumentId, registerSignals(instrumentId, "buy"));
            sellSignalsByInstrumentId.put(instrumentId, registerSignals(instrumentId, "sell"));
        }
    }

    /** Counts every signal, also the ones that do not result in an order. */
    public void signal(long instrumentId, Direction direction) {
        Long2ObjectHashMap<Counter> signals =
                direction == Direction.BUY ? buySignalsByInstrumentId : sellSignalsByInstrumentId;
        signals.get(instrumentId).increment();
    }

    public void bookLive(long instrumentId, boolean live) {
        AtomicInteger bookLive = bookLiveByInstrumentId.get(instrumentId);
        if (bookLive == null) {
            bookLive = registerBook(instrumentId);
        }
        bookLive.set(live ? 1 : 0);
    }

    private Counter registerSignals(long instrumentId, String direction) {
        return Counter.builder("engine.signals")
                .tag("instrument", Long.toString(instrumentId))
                .tag("direction", direction)
                .register(registry);
    }

    private AtomicInteger registerBook(long instrumentId) {
        AtomicInteger bookLive = new AtomicInteger();
        bookLiveByInstrumentId.put(instrumentId, bookLive);
        Gauge.builder("engine.book.live", bookLive, AtomicInteger::get)
                .tag("instrument", Long.toString(instrumentId))
                .register(registry);
        return bookLive;
    }
}
