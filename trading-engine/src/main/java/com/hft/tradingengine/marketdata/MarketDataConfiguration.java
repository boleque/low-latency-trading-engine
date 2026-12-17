package com.hft.tradingengine.marketdata;

import io.aeron.Subscription;
import org.agrona.ErrorHandler;
import org.agrona.collections.Long2ObjectHashMap;
import org.agrona.concurrent.AgentRunner;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

import com.hft.marketdata.MarketDataAdapter;
import com.hft.orderbook.OnHeapOrderBook;
import com.hft.orderbook.DefaultOrderBookManager;
import com.hft.orderbook.OrderBookManager;
import com.hft.strategy.ImbalanceStrategy;
import com.hft.strategy.Strategy;
import com.hft.transport.AeronMessageReceiver;

@Configuration(proxyBeanMethods = false)
@EnableConfigurationProperties({MarketDataProperties.class, OrderBookProperties.class})
public class MarketDataConfiguration {

    private static final Logger LOGGER = LoggerFactory.getLogger(MarketDataConfiguration.class);

    @Bean
    public AeronResources aeronResources(MarketDataProperties properties) {
        return AeronResources.connect(properties);
    }

    @Bean
    public OrderBookManager orderBookManager(OrderBookProperties properties) {
        return new DefaultOrderBookManager(
                () -> new OnHeapOrderBook(
                        properties.orderCapacity(), properties.priceLevelCapacity(), properties.linearSearchLevels()),
                new Long2ObjectHashMap<>());
    }

    @Bean
    public Strategy strategy(OrderBookManager orderBookManager) {
        return new ImbalanceStrategy(orderBookManager, (instrumentId, direction, strength) -> { });
    }

    @Bean
    public ErrorHandler marketDataErrorHandler() {
        return throwable -> LOGGER.error("Market data processing failed", throwable);
    }

    @Bean
    public MarketDataAgent marketDataAgent(
            AeronResources aeronResources,
            OrderBookManager orderBookManager,
            Strategy strategy,
            ErrorHandler marketDataErrorHandler,
            MarketDataProperties properties) {
        MarketDataAdapter adapter = new MarketDataAdapter(
                new OrderBookUpdater(orderBookManager, strategy, marketDataErrorHandler));
        Subscription subscription = aeronResources.aeron()
                .addSubscription(properties.channel(), properties.streamId());
        return new MarketDataAgent(new AeronMessageReceiver(subscription, adapter), properties.fragmentLimit());
    }

    @Bean
    public MarketDataRunner marketDataRunner(
            MarketDataAgent marketDataAgent,
            ErrorHandler marketDataErrorHandler,
            MarketDataProperties properties) {
        return new MarketDataRunner(new AgentRunner(
                properties.idleStrategy().create(), marketDataErrorHandler, null, marketDataAgent));
    }
}
