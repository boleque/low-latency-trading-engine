package com.hft.tradingengine.marketdata;

import java.util.Arrays;
import java.util.List;

import org.springframework.boot.context.properties.ConfigurationProperties;

@ConfigurationProperties("trading-engine")
public record StrategiesProperties(List<StrategyConfig> strategies) {

    /** Instruments of all strategies, without duplicates. */
    public long[] instrumentIds() {
        if (strategies == null) {
            return new long[0];
        }
        return strategies.stream()
                .map(StrategyConfig::instruments)
                .flatMapToLong(Arrays::stream)
                .distinct()
                .toArray();
    }
}
