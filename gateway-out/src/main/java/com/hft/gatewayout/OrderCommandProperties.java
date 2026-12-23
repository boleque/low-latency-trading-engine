package com.hft.gatewayout;

import java.util.Objects;

import org.springframework.boot.context.properties.ConfigurationProperties;

import com.hft.transport.IdleStrategyType;

@ConfigurationProperties("gateway-out.order-command")
public record OrderCommandProperties(
        String channel,
        int streamId,
        int fragmentLimit,
        IdleStrategyType idleStrategy,
        boolean embeddedMediaDriver,
        String aeronDirectoryName) {

    public OrderCommandProperties {
        Objects.requireNonNull(channel, "channel");
        Objects.requireNonNull(idleStrategy, "idleStrategy");
        if (fragmentLimit <= 0) {
            throw new IllegalArgumentException("fragmentLimit must be positive: " + fragmentLimit);
        }
    }
}
