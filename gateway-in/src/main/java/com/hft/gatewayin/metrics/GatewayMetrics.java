package com.hft.gatewayin.metrics;

import java.util.List;
import java.util.Objects;
import java.util.function.BooleanSupplier;
import java.util.function.DoubleSupplier;

import io.micrometer.core.instrument.Counter;
import io.micrometer.core.instrument.Gauge;
import io.micrometer.core.instrument.MeterRegistry;
import org.agrona.collections.Long2ObjectHashMap;
import org.agrona.concurrent.ringbuffer.RingBuffer;

import com.hft.gatewayin.ProductMapping;

public final class GatewayMetrics {

    private final MeterRegistry registry;
    private final Counter droppedMessages;
    private final Counter sequenceGaps;
    private final Long2ObjectHashMap<Counter> snapshotLoads = new Long2ObjectHashMap<>();

    public GatewayMetrics(MeterRegistry registry, List<ProductMapping> products) {
        this.registry = Objects.requireNonNull(registry, "registry");
        this.droppedMessages = Counter.builder("gateway.queue.dropped").register(registry);
        this.sequenceGaps = Counter.builder("gateway.resync")
                .tag("reason", "sequence_gap")
                .register(registry);
        for (ProductMapping product : products) {
            snapshotLoads.put(product.instrumentId(), Counter.builder("gateway.snapshot.loads")
                    .tag("product", product.symbol())
                    .register(registry));
        }
    }

    public void messageDropped() {
        droppedMessages.increment();
    }

    public void sequenceGapDetected() {
        sequenceGaps.increment();
    }

    public void snapshotLoaded(long instrumentId) {
        snapshotLoads.get(instrumentId).increment();
    }

    public void monitorRingBuffer(RingBuffer ringBuffer) {
        Gauge.builder("gateway.queue.size", ringBuffer::size).baseUnit("bytes").register(registry);
    }

    public void monitorEngineConnection(BooleanSupplier connected) {
        Gauge.builder("gateway.engine.connected", () -> connected.getAsBoolean() ? 1 : 0).register(registry);
    }

    public void monitorWebSocket(BooleanSupplier connected, DoubleSupplier idleSeconds) {
        Gauge.builder("gateway.websocket.connected", () -> connected.getAsBoolean() ? 1 : 0).register(registry);
        Gauge.builder("gateway.feed.idle", idleSeconds::getAsDouble).baseUnit("seconds").register(registry);
    }
}
