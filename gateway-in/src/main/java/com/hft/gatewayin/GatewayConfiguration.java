package com.hft.gatewayin;

import java.net.http.HttpClient;
import java.util.HashMap;
import java.util.Map;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.TimeUnit;

import io.aeron.Publication;
import io.micrometer.core.instrument.MeterRegistry;
import org.agrona.ErrorHandler;
import org.agrona.concurrent.AgentRunner;
import org.agrona.concurrent.OneToOneConcurrentArrayQueue;
import org.agrona.concurrent.SystemEpochClock;
import org.agrona.concurrent.SystemNanoClock;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.context.annotation.DependsOn;
import org.springframework.web.client.RestClient;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.hft.gatewayin.acl.coinbase.CoinbaseRestClient;
import com.hft.gatewayin.acl.coinbase.CoinbaseSynchronizer;
import com.hft.gatewayin.acl.coinbase.CoinbaseTranslator;
import com.hft.gatewayin.acl.coinbase.CoinbaseWebSocketClient;
import com.hft.gatewayin.marketdata.PublishingMarketDataListener;
import com.hft.gatewayin.metrics.GatewayMetrics;
import com.hft.marketdata.MarketDataListener;
import com.hft.marketdata.MarketDataPublisher;

@Configuration(proxyBeanMethods = false)
@EnableConfigurationProperties({CoinbaseProperties.class, MarketDataProperties.class})
public class GatewayConfiguration {

    private static final Logger LOGGER = LoggerFactory.getLogger(GatewayConfiguration.class);
    private static final int AGENT_PHASE = 0;
    private static final int WEBSOCKET_PHASE = 1;

    @Bean
    public CoinbaseRestClient coinbaseRestClient(RestClient.Builder restClientBuilder, CoinbaseProperties properties) {
        return new CoinbaseRestClient(
                restClientBuilder.baseUrl(properties.restUrl()).build(),
                SystemNanoClock.INSTANCE,
                properties.rateLimitDelay());
    }

    @Bean
    public AeronResources aeronResources(MarketDataProperties properties) {
        return AeronResources.connect(properties);
    }

    @Bean
    public ErrorHandler gatewayErrorHandler() {
        return throwable -> LOGGER.error("Gateway processing failed", throwable);
    }

    @Bean
    public GatewayMetrics gatewayMetrics(MeterRegistry meterRegistry, CoinbaseProperties properties) {
        return new GatewayMetrics(meterRegistry, properties.productIds());
    }

    @Bean
    public OneToOneConcurrentArrayQueue<String> marketDataQueue(MarketDataProperties properties) {
        return new OneToOneConcurrentArrayQueue<>(properties.queueCapacity());
    }

    @Bean
    public Publication marketDataPublication(AeronResources aeronResources, MarketDataProperties properties) {
        return aeronResources.aeron().addPublication(properties.channel(), properties.streamId());
    }

    @Bean
    @DependsOn("gatewayAgent")
    public CoinbaseWebSocketClient coinbaseWebSocketClient(
            OneToOneConcurrentArrayQueue<String> marketDataQueue,
            ErrorHandler gatewayErrorHandler,
            GatewayMetrics gatewayMetrics,
            CoinbaseProperties properties) {
        return new CoinbaseWebSocketClient(
                marketDataQueue,
                properties.productIds(),
                properties.credentials(),
                SystemEpochClock.INSTANCE,
                HttpClient.newHttpClient(),
                properties.websocketUrl(),
                CompletableFuture.delayedExecutor(properties.reconnectDelay().toMillis(), TimeUnit.MILLISECONDS),
                gatewayErrorHandler,
                gatewayMetrics);
    }

    @Bean
    public CoinbaseWebSocketRunner coinbaseWebSocketRunner(CoinbaseWebSocketClient coinbaseWebSocketClient) {
        return new CoinbaseWebSocketRunner(coinbaseWebSocketClient, WEBSOCKET_PHASE);
    }

    @Bean
    public GatewayAgent gatewayAgent(
            OneToOneConcurrentArrayQueue<String> marketDataQueue,
            Publication marketDataPublication,
            CoinbaseRestClient coinbaseRestClient,
            ObjectMapper objectMapper,
            ErrorHandler gatewayErrorHandler,
            GatewayMetrics gatewayMetrics,
            CoinbaseProperties coinbaseProperties,
            MarketDataProperties marketDataProperties) {
        MarketDataListener listener = new PublishingMarketDataListener(
                new MarketDataPublisher(marketDataPublication), marketDataProperties.idleStrategy().create());

        Map<String, CoinbaseSynchronizer> synchronizersByProductId = new HashMap<>();
        for (ProductMapping product : coinbaseProperties.products()) {
            synchronizersByProductId.put(product.productId(), new CoinbaseSynchronizer(
                    () -> coinbaseRestClient.fetchSnapshot(product.productId()),
                    new CoinbaseTranslator(product.instrumentId(), listener),
                    product.productId(),
                    gatewayMetrics));
        }

        return new GatewayAgent(
                marketDataQueue,
                objectMapper,
                synchronizersByProductId,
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
