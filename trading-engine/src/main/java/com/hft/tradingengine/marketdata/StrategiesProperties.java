package com.hft.tradingengine.marketdata;

import java.util.List;

import org.springframework.boot.context.properties.ConfigurationProperties;

@ConfigurationProperties("trading-engine")
public record StrategiesProperties(List<StrategyConfig> strategies) {
}
