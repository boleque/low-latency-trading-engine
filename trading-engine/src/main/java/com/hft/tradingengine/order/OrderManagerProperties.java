package com.hft.tradingengine.order;

import org.springframework.boot.context.properties.ConfigurationProperties;

@ConfigurationProperties("trading-engine.order-manager")
public record OrderManagerProperties(long orderQuantity) {

    public OrderManagerProperties {
        if (orderQuantity <= 0) {
            throw new IllegalArgumentException("orderQuantity must be positive: " + orderQuantity);
        }
    }
}
