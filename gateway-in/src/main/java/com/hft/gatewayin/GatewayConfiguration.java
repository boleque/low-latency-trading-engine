package com.hft.gatewayin;

import java.net.http.HttpClient;
import java.nio.ByteBuffer;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicBoolean;

import io.aeron.Publication;
import io.micrometer.core.instrument.MeterRegistry;
import org.agrona.ErrorHandler;
import org.agrona.concurrent.AgentRunner;
import org.agrona.concurrent.SystemEpochClock;
import org.agrona.concurrent.UnsafeBuffer;
import org.agrona.concurrent.ringbuffer.OneToOneRingBuffer;
import org.agrona.concurrent.ringbuffer.RingBuffer;
import org.agrona.concurrent.ringbuffer.RingBufferDescriptor;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.context.annotation.DependsOn;

import com.hft.bitfinexconnector.BitfinexWebSocket;
import com.hft.bitfinexconnector.marketdata.BitfinexBookCommands;
import com.hft.bitfinexconnector.marketdata.BitfinexBookParser;
import com.hft.bitfinexconnector.marketdata.BitfinexSynchronizer;
import com.hft.bitfinexconnector.marketdata.BitfinexTranslator;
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
        return new GatewayMetrics(meterRegistry, properties.products());
    }

    @Bean
    public RingBuffer marketDataRingBuffer(MarketDataProperties properties) {
        return new OneToOneRingBuffer(new UnsafeBuffer(ByteBuffer.allocateDirect(
                properties.ringBufferCapacity() + RingBufferDescriptor.TRAILER_LENGTH)));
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
    public BitfinexWebSocket bitfinexWebSocket(
            RingBuffer marketDataRingBuffer,
            AtomicBoolean snapshotRequested,
            ErrorHandler gatewayErrorHandler,
            GatewayMetrics gatewayMetrics,
            BitfinexProperties properties) {
        List<String> openMessages = BitfinexBookCommands.openMessages(properties.symbols(), properties.bookLength());
        BitfinexWebSocket webSocket = new BitfinexWebSocket(
                marketDataRingBuffer,
                () -> openMessages,
                snapshotRequested,
                SystemEpochClock.INSTANCE,
                HttpClient.newHttpClient(),
                properties.websocketUrl(),
                CompletableFuture.delayedExecutor(properties.reconnectDelay().toMillis(), TimeUnit.MILLISECONDS),
                gatewayErrorHandler,
                gatewayMetrics::messageDropped);
        gatewayMetrics.monitorWebSocket(webSocket::isConnected, webSocket::idleSeconds);
        return webSocket;
    }

    @Bean
    public BitfinexWebSocketRunner bitfinexWebSocketRunner(BitfinexWebSocket bitfinexWebSocket) {
        return new BitfinexWebSocketRunner(bitfinexWebSocket, WEBSOCKET_PHASE);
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

        Map<Long, BitfinexTranslator> translatorsByInstrumentId = new HashMap<>();
        for (ProductMapping product : bitfinexProperties.products()) {
            translatorsByInstrumentId.put(product.instrumentId(), new BitfinexTranslator(product.instrumentId(), listener));
        }
        return new BitfinexSynchronizer(translatorsByInstrumentId, snapshotRequested, gatewayMetrics::snapshotLoaded);
    }

    @Bean
    public GatewayAgent gatewayAgent(
            RingBuffer marketDataRingBuffer,
            Publication marketDataPublication,
            BitfinexSynchronizer bitfinexSynchronizer,
            ErrorHandler gatewayErrorHandler,
            GatewayMetrics gatewayMetrics,
            BitfinexProperties bitfinexProperties,
            MarketDataProperties marketDataProperties) {
        Map<String, Long> instrumentIdsBySymbol = new HashMap<>();
        for (ProductMapping product : bitfinexProperties.products()) {
            instrumentIdsBySymbol.put(product.symbol(), product.instrumentId());
        }
        return new GatewayAgent(
                marketDataRingBuffer,
                new BitfinexBookParser(instrumentIdsBySymbol, bitfinexProperties.bookLength(), bitfinexSynchronizer),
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
