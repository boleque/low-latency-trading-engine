package com.hft.tradingengine.marketdata;

import java.util.Arrays;
import java.util.Objects;

import io.aeron.Subscription;
import io.micrometer.core.instrument.MeterRegistry;
import org.agrona.ErrorHandler;
import org.agrona.collections.Long2ObjectHashMap;
import org.agrona.concurrent.AgentRunner;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

import com.hft.marketdata.MarketDataAdapter;
import com.hft.tradingengine.metrics.EngineMetrics;
import com.hft.tradingengine.orderbook.DefaultOrderBookManager;
import com.hft.tradingengine.orderbook.OrderBookManager;
import com.hft.tradingengine.orderbook.onheap.OnHeapOrderBook;
import com.hft.tradingengine.strategy.ImbalanceStrategy;
import com.hft.tradingengine.strategy.SignalListener;
import com.hft.tradingengine.strategy.Strategy;
import com.hft.transport.AeronMessageReceiver;

@Configuration(proxyBeanMethods = false)
@EnableConfigurationProperties({MarketDataProperties.class, OrderBookProperties.class, StrategiesProperties.class})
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
    public Long2ObjectHashMap<Strategy[]> strategiesByInstrumentId(
            OrderBookManager orderBookManager,
            SignalListener signalListener,
            StrategiesProperties properties) {
        Long2ObjectHashMap<Strategy[]> strategiesByInstrumentId = new Long2ObjectHashMap<>();
        if (properties.strategies() == null) {
            return strategiesByInstrumentId;
        }
        for (StrategyConfig config : properties.strategies()) {
            Strategy strategy = createStrategy(orderBookManager, signalListener, config);
            for (long instrumentId : config.instruments()) {
                Strategy[] strategies = strategiesByInstrumentId.get(instrumentId);
                if (strategies == null) {
                    strategiesByInstrumentId.put(instrumentId, new Strategy[] {strategy});
                } else {
                    Strategy[] extended = Arrays.copyOf(strategies, strategies.length + 1);
                    extended[strategies.length] = strategy;
                    strategiesByInstrumentId.put(instrumentId, extended);
                }
            }
        }
        return strategiesByInstrumentId;
    }

    @Bean
    public EngineMetrics engineMetrics(
            MeterRegistry meterRegistry,
            Long2ObjectHashMap<Strategy[]> strategiesByInstrumentId) {
        return new EngineMetrics(meterRegistry, strategiesByInstrumentId.keySet());
    }

    @Bean
    public ErrorHandler marketDataErrorHandler() {
        return throwable -> LOGGER.error("Market data processing failed", throwable);
    }

    @Bean
    public MarketDataAgent marketDataAgent(
            AeronResources aeronResources,
            OrderBookManager orderBookManager,
            Long2ObjectHashMap<Strategy[]> strategiesByInstrumentId,
            EngineMetrics engineMetrics,
            ErrorHandler marketDataErrorHandler,
            MarketDataProperties properties) {
        MarketDataAdapter adapter = new MarketDataAdapter(
                new OrderBookUpdater(
                        orderBookManager, strategiesByInstrumentId, engineMetrics, marketDataErrorHandler));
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

    private static Strategy createStrategy(
            OrderBookManager orderBookManager,
            SignalListener signalListener,
            StrategyConfig config) {
        Objects.requireNonNull(config.type(), "strategy type");
        Objects.requireNonNull(config.instruments(), "strategy instruments");
        return switch (config.type()) {
            case IMBALANCE -> new ImbalanceStrategy(
                    orderBookManager,
                    signalListener,
                    Objects.requireNonNull(config.imbalance(), "imbalance parameters").threshold());
        };
    }
}
