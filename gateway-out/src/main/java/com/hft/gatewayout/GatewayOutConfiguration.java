package com.hft.gatewayout;

import java.nio.ByteBuffer;
import java.util.concurrent.atomic.AtomicBoolean;

import io.aeron.Subscription;
import io.micrometer.core.instrument.MeterRegistry;
import org.agrona.ErrorHandler;
import org.agrona.concurrent.AgentRunner;
import org.agrona.concurrent.SystemEpochClock;
import org.agrona.concurrent.SystemEpochMicroClock;
import org.agrona.concurrent.UnsafeBuffer;
import org.agrona.concurrent.ringbuffer.OneToOneRingBuffer;
import org.agrona.concurrent.ringbuffer.RingBuffer;
import org.agrona.concurrent.ringbuffer.RingBufferDescriptor;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

import com.hft.bitfinexconnector.BitfinexWebSocket;
import com.hft.bitfinexconnector.out.BitfinexAuthMessageSupplier;
import com.hft.bitfinexconnector.out.BitfinexAuthSigner;
import com.hft.bitfinexconnector.out.BitfinexMessageBuilder;
import com.hft.bitfinexconnector.out.BitfinexParser;
import com.hft.gatewayout.metrics.GatewayMetrics;
import com.hft.order.OrderCommandAdapter;
import com.hft.transport.AeronMessageReceiver;

@Configuration(proxyBeanMethods = false)
@EnableConfigurationProperties({BitfinexProperties.class, OrderCommandProperties.class})
public class GatewayOutConfiguration {

    private static final Logger LOGGER = LoggerFactory.getLogger(GatewayOutConfiguration.class);
    private static final int AGENT_PHASE = 0;
    private static final int WEBSOCKET_PHASE = 1;
    private static final int OUTBOUND_RING_BUFFER_CAPACITY = 4096;

    @Bean
    public AeronResources aeronResources(OrderCommandProperties properties) {
        return AeronResources.connect(properties);
    }

    @Bean
    public GatewayMetrics gatewayMetrics(MeterRegistry meterRegistry) {
        return new GatewayMetrics(meterRegistry);
    }

    @Bean
    public ErrorHandler gatewayOutErrorHandler() {
        return throwable -> LOGGER.error("Gateway out processing failed", throwable);
    }

    @Bean
    public RingBuffer inboundRingBuffer(BitfinexProperties properties) {
        return new OneToOneRingBuffer(new UnsafeBuffer(ByteBuffer.allocateDirect(
                properties.inboundRingBufferCapacity() + RingBufferDescriptor.TRAILER_LENGTH)));
    }

    @Bean
    public RingBuffer outboundRingBuffer() {
        return new OneToOneRingBuffer(new UnsafeBuffer(ByteBuffer.allocateDirect(
                OUTBOUND_RING_BUFFER_CAPACITY + RingBufferDescriptor.TRAILER_LENGTH)));
    }

    @Bean
    public BitfinexWebSocket bitfinexWebSocket(
            RingBuffer inboundRingBuffer,
            RingBuffer outboundRingBuffer,
            ErrorHandler gatewayOutErrorHandler,
            GatewayMetrics gatewayMetrics,
            BitfinexProperties properties) {
        BitfinexAuthMessageSupplier authMessageSupplier = new BitfinexAuthMessageSupplier(
                new BitfinexMessageBuilder(properties.instruments()),
                new BitfinexAuthSigner(properties.apiSecret(), new SystemEpochMicroClock()),
                properties.apiKey(),
                properties.instruments());
        BitfinexWebSocket webSocket = new BitfinexWebSocket(
                inboundRingBuffer,
                outboundRingBuffer,
                authMessageSupplier,
                new AtomicBoolean(),
                SystemEpochClock.INSTANCE,
                properties.websocketUrl(),
                properties.reconnectDelay(),
                gatewayOutErrorHandler,
                () -> LOGGER.warn("Inbound Bitfinex message dropped"));
        gatewayMetrics.monitorWebSocket(webSocket::isConnected);
        return webSocket;
    }

    @Bean
    public BitfinexWebSocketRunner bitfinexWebSocketRunner(BitfinexWebSocket bitfinexWebSocket) {
        return new BitfinexWebSocketRunner(bitfinexWebSocket, WEBSOCKET_PHASE);
    }

    @Bean
    public BitfinexOrderCommandListener bitfinexOrderCommandListener(
            BitfinexWebSocket bitfinexWebSocket,
            GatewayMetrics gatewayMetrics,
            BitfinexProperties properties) {
        return new BitfinexOrderCommandListener(
                new BitfinexMessageBuilder(properties.instruments()), bitfinexWebSocket, gatewayMetrics);
    }

    @Bean
    public BitfinexEventListener bitfinexEventListener(GatewayMetrics gatewayMetrics) {
        return new BitfinexEventListener(gatewayMetrics);
    }

    @Bean
    public GatewayOutAgent gatewayOutAgent(
            AeronResources aeronResources,
            RingBuffer inboundRingBuffer,
            BitfinexOrderCommandListener bitfinexOrderCommandListener,
            BitfinexEventListener bitfinexEventListener,
            ErrorHandler gatewayOutErrorHandler,
            GatewayMetrics gatewayMetrics,
            BitfinexProperties bitfinexProperties,
            OrderCommandProperties properties) {
        Subscription subscription = aeronResources.aeron()
                .addSubscription(properties.channel(), properties.streamId());
        return new GatewayOutAgent(
                new AeronMessageReceiver(subscription, new OrderCommandAdapter(bitfinexOrderCommandListener)),
                inboundRingBuffer,
                new BitfinexParser(bitfinexProperties.instruments(), bitfinexEventListener),
                properties.fragmentLimit(),
                gatewayOutErrorHandler,
                gatewayMetrics);
    }

    @Bean
    public GatewayRunner gatewayRunner(
            GatewayOutAgent gatewayOutAgent,
            ErrorHandler gatewayOutErrorHandler,
            OrderCommandProperties properties) {
        return new GatewayRunner(new AgentRunner(
                properties.idleStrategy().create(), gatewayOutErrorHandler, null, gatewayOutAgent), AGENT_PHASE);
    }
}
