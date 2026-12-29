package com.hft.gatewayout.metrics;

import java.util.Objects;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.function.BooleanSupplier;

import io.micrometer.core.instrument.Counter;
import io.micrometer.core.instrument.Gauge;
import io.micrometer.core.instrument.MeterRegistry;

public final class GatewayMetrics {

    private final MeterRegistry registry;
    private final AtomicInteger authenticated = new AtomicInteger();
    private final Counter ordersSent;
    private final Counter ordersAccepted;
    private final Counter ordersRejected;

    public GatewayMetrics(MeterRegistry registry) {
        this.registry = Objects.requireNonNull(registry, "registry");
        Gauge.builder("gateway.websocket.authenticated", authenticated, AtomicInteger::get).register(registry);
        this.ordersSent = Counter.builder("gateway.orders.sent").register(registry);
        this.ordersAccepted = registerResponses("accepted");
        this.ordersRejected = registerResponses("rejected");
    }

    public void orderSent() {
        ordersSent.increment();
    }

    public void orderResponse(boolean accepted) {
        (accepted ? ordersAccepted : ordersRejected).increment();
    }

    public void authenticated(boolean value) {
        authenticated.set(value ? 1 : 0);
    }

    public void monitorWebSocket(BooleanSupplier connected) {
        Gauge.builder("gateway.websocket.connected", () -> connected.getAsBoolean() ? 1 : 0).register(registry);
    }

    private Counter registerResponses(String result) {
        return Counter.builder("gateway.orders.responses").tag("result", result).register(registry);
    }
}
