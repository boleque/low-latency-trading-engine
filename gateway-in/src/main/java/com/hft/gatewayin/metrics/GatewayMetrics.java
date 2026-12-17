package com.hft.gatewayin.metrics;

import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Queue;
import java.util.concurrent.TimeUnit;
import java.util.function.BooleanSupplier;
import java.util.function.DoubleSupplier;

import io.micrometer.core.instrument.Counter;
import io.micrometer.core.instrument.Gauge;
import io.micrometer.core.instrument.MeterRegistry;
import io.micrometer.core.instrument.Timer;

public final class GatewayMetrics {

    private final MeterRegistry registry;
    private final Counter droppedMessages;
    private final Map<String, Counter> snapshotLoads = new HashMap<>();
    private final Map<String, Timer> snapshotDurations = new HashMap<>();

    public GatewayMetrics(MeterRegistry registry, List<String> productIds) {
        this.registry = Objects.requireNonNull(registry, "registry");
        this.droppedMessages = Counter.builder("gateway.queue.dropped").register(registry);
        for (String productId : productIds) {
            snapshotLoads.put(productId, Counter.builder("gateway.snapshot.loads")
                    .tag("product", productId)
                    .register(registry));
            snapshotDurations.put(productId, Timer.builder("gateway.snapshot.duration")
                    .tag("product", productId)
                    .register(registry));
        }
    }

    public void messageDropped() {
        droppedMessages.increment();
    }

    public void snapshotLoaded(String productId, long durationNanos) {
        snapshotLoads.get(productId).increment();
        snapshotDurations.get(productId).record(durationNanos, TimeUnit.NANOSECONDS);
    }

    public void monitorQueue(Queue<?> queue) {
        Gauge.builder("gateway.queue.size", queue::size).register(registry);
    }

    public void monitorEngineConnection(BooleanSupplier connected) {
        Gauge.builder("gateway.engine.connected", () -> connected.getAsBoolean() ? 1 : 0).register(registry);
    }

    public void monitorWebSocket(BooleanSupplier connected, DoubleSupplier idleSeconds) {
        Gauge.builder("gateway.websocket.connected", () -> connected.getAsBoolean() ? 1 : 0).register(registry);
        Gauge.builder("gateway.feed.idle", idleSeconds::getAsDouble).baseUnit("seconds").register(registry);
    }
}
