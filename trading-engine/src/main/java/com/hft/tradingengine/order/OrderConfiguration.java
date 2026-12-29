package com.hft.tradingengine.order;

import org.agrona.concurrent.SystemEpochClock;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

import com.hft.order.OrderCommandPublisher;
import com.hft.tradingengine.marketdata.AeronResources;
import com.hft.tradingengine.marketdata.StrategiesProperties;
import com.hft.tradingengine.metrics.EngineMetrics;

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
            EngineMetrics engineMetrics,
            OrderManagerProperties properties) {
        return new OrderManager(
                orderCommandPublisher,
                strategiesProperties.instrumentIds(),
                properties.orderQuantity(),
                SystemEpochClock.INSTANCE,
                engineMetrics);
    }
}
