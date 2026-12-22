package com.hft.tradingengine.order;

import java.util.Arrays;

import org.agrona.concurrent.SystemEpochClock;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

import com.hft.order.OrderCommandPublisher;
import com.hft.tradingengine.marketdata.AeronResources;
import com.hft.tradingengine.marketdata.StrategiesProperties;
import com.hft.tradingengine.marketdata.StrategyConfig;

@Configuration(proxyBeanMethods = false)
@EnableConfigurationProperties(OrderManagerProperties.class)
public class OrderConfiguration {

    @Bean
    public OrderCommandPublisher orderCommandPublisher(AeronResources aeronResources, OrderManagerProperties properties) {
        return new OrderCommandPublisher(aeronResources.aeron()
                .addExclusivePublication(properties.commandChannel(), properties.commandStreamId()));
    }

    @Bean
    public OrderManager orderManager(
            OrderCommandPublisher orderCommandPublisher,
            StrategiesProperties strategiesProperties,
            OrderManagerProperties properties) {
        return new OrderManager(
                orderCommandPublisher,
                instrumentIds(strategiesProperties),
                properties.orderQuantity(),
                SystemEpochClock.INSTANCE);
    }

    private static long[] instrumentIds(StrategiesProperties properties) {
        if (properties.strategies() == null) {
            return new long[0];
        }
        return properties.strategies().stream()
                .map(StrategyConfig::instruments)
                .flatMapToLong(Arrays::stream)
                .distinct()
                .toArray();
    }
}
