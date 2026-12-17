package com.hft.gatewayin;

import java.net.http.HttpClient;
import java.util.HashMap;
import java.util.Map;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicBoolean;

import io.aeron.Publication;
import io.micrometer.core.instrument.MeterRegistry;
import org.agrona.ErrorHandler;
import org.agrona.concurrent.AgentRunner;
import org.agrona.concurrent.OneToOneConcurrentArrayQueue;
import org.agrona.concurrent.SystemEpochClock;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.context.annotation.DependsOn;

import com.hft.gatewayin.acl.bitfinex.BitfinexParser;
import com.hft.gatewayin.acl.bitfinex.BitfinexSynchronizer;
import com.hft.gatewayin.acl.bitfinex.BitfinexTranslator;
import com.hft.gatewayin.acl.bitfinex.BitfinexWebSocketClient;
import com.hft.gatewayin.marketdata.PublishingMarketDataListener;
import com.hft.gatewayin.metrics.GatewayMetrics;
import com.hft.marketdata.MarketDataListener;
import com.hft.marketdata.MarketDataPublisher;

@Configuration(proxyBeanMethods = false)
@EnableConfigurationProperties({BitfinexProperties.class, MarketDataProperties.class})
public class GatewayConfiguration {

    private static final Logger LOGGER = LoggerFactory.getLogger(GatewayConfiguration.class);
    private static final int AGENT_PHASE = 0;
    private static final int WEBSOCKET_PHASE = 1;

    @Bean
    public AeronResources aeronResources(MarketDataProperties properties) {
        return AeronResources.connect(properties);
    }

    @Bean
    public ErrorHandler gatewayErrorHandler() {
        return throwable -> LOGGER.error("Gateway processing failed", throwable);
    }

    @Bean
    public GatewayMetrics gatewayMetrics(MeterRegistry meterRegistry, BitfinexProperties properties) {
        return new GatewayMetrics(meterRegistry, properties.symbols());
    }

    @Bean
    public OneToOneConcurrentArrayQueue<String> marketDataQueue(MarketDataProperties properties) {
        return new OneToOneConcurrentArrayQueue<>(properties.queueCapacity());
    }

    @Bean
    public AtomicBoolean snapshotRequested() {
        return new AtomicBoolean();
    }

    @Bean
    public Publication marketDataPublication(AeronResources aeronResources, MarketDataProperties properties) {
        return aeronResources.aeron().addPublication(properties.channel(), properties.streamId());
    }

    @Bean
    @DependsOn("gatewayAgent")
    public BitfinexWebSocketClient bitfinexWebSocketClient(
            OneToOneConcurrentArrayQueue<String> marketDataQueue,
            AtomicBoolean snapshotRequested,
            ErrorHandler gatewayErrorHandler,
            GatewayMetrics gatewayMetrics,
            BitfinexProperties properties) {
        return new BitfinexWebSocketClient(
                marketDataQueue,
                properties.symbols(),
                properties.bookLength(),
                snapshotRequested,
                SystemEpochClock.INSTANCE,
                HttpClient.newHttpClient(),
                properties.websocketUrl(),
                CompletableFuture.delayedExecutor(properties.reconnectDelay().toMillis(), TimeUnit.MILLISECONDS),
                gatewayErrorHandler,
                gatewayMetrics);
    }

    @Bean
    public BitfinexWebSocketRunner bitfinexWebSocketRunner(BitfinexWebSocketClient bitfinexWebSocketClient) {
        return new BitfinexWebSocketRunner(bitfinexWebSocketClient, WEBSOCKET_PHASE);
    }

    @Bean
    public BitfinexSynchronizer bitfinexSynchronizer(
            Publication marketDataPublication,
            AtomicBoolean snapshotRequested,
            GatewayMetrics gatewayMetrics,
            BitfinexProperties bitfinexProperties,
            MarketDataProperties marketDataProperties) {
        MarketDataListener listener = new PublishingMarketDataListener(
                new MarketDataPublisher(marketDataPublication), marketDataProperties.idleStrategy().create());

        Map<String, BitfinexTranslator> translatorsBySymbol = new HashMap<>();
        for (ProductMapping product : bitfinexProperties.products()) {
            translatorsBySymbol.put(product.symbol(), new BitfinexTranslator(product.instrumentId(), listener));
        }
        return new BitfinexSynchronizer(translatorsBySymbol, snapshotRequested, gatewayMetrics);
    }

    @Bean
    public GatewayAgent gatewayAgent(
            OneToOneConcurrentArrayQueue<String> marketDataQueue,
            Publication marketDataPublication,
            BitfinexSynchronizer bitfinexSynchronizer,
            ErrorHandler gatewayErrorHandler,
            GatewayMetrics gatewayMetrics,
            MarketDataProperties marketDataProperties) {
        return new GatewayAgent(
                marketDataQueue,
                new BitfinexParser(),
                bitfinexSynchronizer,
                marketDataPublication::isConnected,
                marketDataProperties.drainLimit(),
                gatewayErrorHandler,
                gatewayMetrics);
    }

    @Bean
    public GatewayRunner gatewayRunner(
            GatewayAgent gatewayAgent,
            ErrorHandler gatewayErrorHandler,
            MarketDataProperties properties) {
        return new GatewayRunner(new AgentRunner(
                properties.idleStrategy().create(), gatewayErrorHandler, null, gatewayAgent), AGENT_PHASE);
    }
}
