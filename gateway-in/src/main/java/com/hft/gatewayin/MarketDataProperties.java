package com.hft.gatewayin;

import java.util.Objects;

import org.springframework.boot.context.properties.ConfigurationProperties;

@ConfigurationProperties("gateway-in.market-data")
public record MarketDataProperties(
        String channel,
        int streamId,
        int queueCapacity,
        int drainLimit,
        IdleStrategyType idleStrategy,
        boolean embeddedMediaDriver,
        String aeronDirectoryName) {

    public MarketDataProperties {
        Objects.requireNonNull(channel, "channel");
        Objects.requireNonNull(idleStrategy, "idleStrategy");
        if (queueCapacity <= 0) {
            throw new IllegalArgumentException("queueCapacity must be positive: " + queueCapacity);
        }
        if (drainLimit <= 0) {
            throw new IllegalArgumentException("drainLimit must be positive: " + drainLimit);
        }
    }
}
