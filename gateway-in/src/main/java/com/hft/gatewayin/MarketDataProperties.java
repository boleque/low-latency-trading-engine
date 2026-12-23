package com.hft.gatewayin;

import java.util.Objects;

import org.springframework.boot.context.properties.ConfigurationProperties;

import com.hft.transport.IdleStrategyType;

@ConfigurationProperties("gateway-in.market-data")
public record MarketDataProperties(
        String channel,
        int streamId,
        int inboundRingBufferCapacity,
        int drainLimit,
        IdleStrategyType idleStrategy,
        boolean embeddedMediaDriver,
        String aeronDirectoryName) {

    public MarketDataProperties {
        Objects.requireNonNull(channel, "channel");
        Objects.requireNonNull(idleStrategy, "idleStrategy");
        if (inboundRingBufferCapacity <= 0) {
            throw new IllegalArgumentException("inboundRingBufferCapacity must be positive: " + inboundRingBufferCapacity);
        }
        if (drainLimit <= 0) {
            throw new IllegalArgumentException("drainLimit must be positive: " + drainLimit);
        }
    }
}
