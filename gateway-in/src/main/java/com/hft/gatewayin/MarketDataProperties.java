package com.hft.gatewayin;

import java.util.Objects;

import org.springframework.boot.context.properties.ConfigurationProperties;

@ConfigurationProperties("gateway-in.market-data")
public record MarketDataProperties(
        String channel,
        int streamId,
        int ringBufferCapacity,
        int drainLimit,
        IdleStrategyType idleStrategy,
        boolean embeddedMediaDriver,
        String aeronDirectoryName) {

    public MarketDataProperties {
        Objects.requireNonNull(channel, "channel");
        Objects.requireNonNull(idleStrategy, "idleStrategy");
        if (ringBufferCapacity <= 0) {
            throw new IllegalArgumentException("ringBufferCapacity must be positive: " + ringBufferCapacity);
        }
        if (drainLimit <= 0) {
            throw new IllegalArgumentException("drainLimit must be positive: " + drainLimit);
        }
    }
}
