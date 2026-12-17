package com.hft.tradingengine.marketdata;

import org.springframework.boot.context.properties.ConfigurationProperties;

@ConfigurationProperties("trading-engine.order-book")
public record OrderBookProperties(int orderCapacity, int priceLevelCapacity, int linearSearchLevels) {

    public OrderBookProperties {
        if (orderCapacity < 0) {
            throw new IllegalArgumentException("orderCapacity must not be negative: " + orderCapacity);
        }
        if (priceLevelCapacity < 0) {
            throw new IllegalArgumentException("priceLevelCapacity must not be negative: " + priceLevelCapacity);
        }
        if (linearSearchLevels < 0) {
            throw new IllegalArgumentException("linearSearchLevels must not be negative: " + linearSearchLevels);
        }
    }
}
