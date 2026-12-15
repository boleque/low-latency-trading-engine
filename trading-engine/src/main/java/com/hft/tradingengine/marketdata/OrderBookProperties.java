package com.hft.tradingengine.marketdata;

import org.springframework.boot.context.properties.ConfigurationProperties;

@ConfigurationProperties("trading-engine.order-book")
public record OrderBookProperties(int orderCapacity, int priceLevelCapacity, int linearSearchLevels) {
}
