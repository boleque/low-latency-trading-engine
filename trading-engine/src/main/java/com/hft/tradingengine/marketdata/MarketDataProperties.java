package com.hft.tradingengine.marketdata;

import java.util.Objects;

import org.springframework.boot.context.properties.ConfigurationProperties;

import com.hft.transport.IdleStrategyType;

@ConfigurationProperties("trading-engine.market-data")
public record MarketDataProperties(
        String channel,
        int streamId,
        int fragmentLimit,
        IdleStrategyType idleStrategy,
        boolean embeddedMediaDriver,
        String aeronDirectoryName) {

    public MarketDataProperties {
        Objects.requireNonNull(channel, "channel");
        Objects.requireNonNull(idleStrategy, "idleStrategy");
        if (fragmentLimit <= 0) {
            throw new IllegalArgumentException("fragmentLimit must be positive: " + fragmentLimit);
        }
    }
}
