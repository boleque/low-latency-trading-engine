package com.hft.tradingengine.marketdata;

public record StrategyConfig(StrategyType type, long[] instruments, ImbalanceParams imbalance) {
}
