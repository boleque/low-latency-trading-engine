package com.hft.tradingengine.metrics;

import java.util.Collection;
import java.util.Objects;
import java.util.concurrent.atomic.AtomicInteger;

import io.micrometer.core.instrument.Gauge;
import io.micrometer.core.instrument.MeterRegistry;
import org.agrona.collections.Long2ObjectHashMap;

public final class EngineMetrics {

    private final MeterRegistry registry;

    private final Long2ObjectHashMap<AtomicInteger> bookLiveByInstrumentId = new Long2ObjectHashMap<>();

    public EngineMetrics(MeterRegistry registry, Collection<Long> instrumentIds) {
        this.registry = Objects.requireNonNull(registry, "registry");
        for (long instrumentId : instrumentIds) {
            registerBook(instrumentId);
        }
    }

    public void bookLive(long instrumentId, boolean live) {
        AtomicInteger bookLive = bookLiveByInstrumentId.get(instrumentId);
        if (bookLive == null) {
            bookLive = registerBook(instrumentId);
        }
        bookLive.set(live ? 1 : 0);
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
