package com.hft.tradingengine.order;

import java.util.Objects;

import org.springframework.boot.context.properties.ConfigurationProperties;

@ConfigurationProperties("trading-engine.order-manager")
public record OrderManagerProperties(long orderQuantity, String commandChannel, int commandStreamId) {

    public OrderManagerProperties {
        if (orderQuantity <= 0) {
            throw new IllegalArgumentException("orderQuantity must be positive: " + orderQuantity);
        }
        Objects.requireNonNull(commandChannel, "commandChannel");
    }
}
