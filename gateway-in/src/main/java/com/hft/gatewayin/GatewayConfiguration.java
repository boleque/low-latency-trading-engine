package com.hft.gatewayin;

import java.nio.ByteBuffer;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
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
import com.hft.bitfinexconnector.in.BitfinexBookCommands;
import com.hft.bitfinexconnector.in.BitfinexBookParser;
import com.hft.bitfinexconnector.in.BitfinexBookHandler;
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
    private static final int OUTBOUND_RING_BUFFER_CAPACITY = 4096;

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
    public RingBuffer inboundRingBuffer(MarketDataProperties properties) {
        return new OneToOneRingBuffer(new UnsafeBuffer(ByteBuffer.allocateDirect(
                properties.inboundRingBufferCapacity() + RingBufferDescriptor.TRAILER_LENGTH)));
    }

    @Bean
    public RingBuffer outboundRingBuffer() {
        return new OneToOneRingBuffer(new UnsafeBuffer(ByteBuffer.allocateDirect(
                OUTBOUND_RING_BUFFER_CAPACITY + RingBufferDescriptor.TRAILER_LENGTH)));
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
            RingBuffer inboundRingBuffer,
            RingBuffer outboundRingBuffer,
            AtomicBoolean snapshotRequested,
            ErrorHandler gatewayErrorHandler,
            GatewayMetrics gatewayMetrics,
            BitfinexProperties properties) {
        List<String> onConnectMessages = BitfinexBookCommands.onConnectMessages(properties.symbols(), properties.bookLength());
        BitfinexWebSocket webSocket = new BitfinexWebSocket(
                inboundRingBuffer,
                outboundRingBuffer,
                () -> onConnectMessages,
                snapshotRequested,
                SystemEpochClock.INSTANCE,
                properties.websocketUrl(),
                properties.reconnectDelay(),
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
    public BitfinexBookHandler bitfinexBookHandler(
            Publication marketDataPublication,
            AtomicBoolean snapshotRequested,
            GatewayMetrics gatewayMetrics,
            BitfinexProperties bitfinexProperties,
            MarketDataProperties marketDataProperties) {
        MarketDataListener listener = new PublishingMarketDataListener(
                new MarketDataPublisher(marketDataPublication), marketDataProperties.idleStrategy().create());

        List<Long> instrumentIds = new ArrayList<>();
        for (ProductMapping product : bitfinexProperties.products()) {
            instrumentIds.add(product.instrumentId());
        }
        return new BitfinexBookHandler(
                instrumentIds,
                listener,
                snapshotRequested,
                gatewayMetrics::snapshotLoaded,
                gatewayMetrics::sequenceGapDetected);
    }

    @Bean
    public GatewayAgent gatewayAgent(
            RingBuffer inboundRingBuffer,
            Publication marketDataPublication,
            BitfinexBookHandler bitfinexBookHandler,
            ErrorHandler gatewayErrorHandler,
            GatewayMetrics gatewayMetrics,
            BitfinexProperties bitfinexProperties,
            MarketDataProperties marketDataProperties) {
        Map<String, Long> instrumentIdsBySymbol = new HashMap<>();
        for (ProductMapping product : bitfinexProperties.products()) {
            instrumentIdsBySymbol.put(product.symbol(), product.instrumentId());
        }
        return new GatewayAgent(
                inboundRingBuffer,
                new BitfinexBookParser(instrumentIdsBySymbol, bitfinexBookHandler),
                bitfinexBookHandler,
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
