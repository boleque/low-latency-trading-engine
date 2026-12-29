package com.hft.gatewayout;

import java.util.Objects;

import org.agrona.ErrorHandler;
import org.agrona.MutableDirectBuffer;
import org.agrona.concurrent.Agent;
import org.agrona.concurrent.MessageHandler;
import org.agrona.concurrent.ringbuffer.RingBuffer;

import com.hft.bitfinexconnector.BitfinexRecordType;
import com.hft.bitfinexconnector.out.BitfinexParser;
import com.hft.gatewayout.metrics.GatewayMetrics;
import com.hft.transport.MessageReceiver;

public final class GatewayOutAgent implements Agent {

    private final MessageReceiver orderCommandReceiver;
    private final RingBuffer inboundRingBuffer;
    private final BitfinexParser parser;
    private final int fragmentLimit;
    private final ErrorHandler errorHandler;
    private final GatewayMetrics metrics;
    private final MessageHandler processor = this::process;

    public GatewayOutAgent(
            MessageReceiver orderCommandReceiver,
            RingBuffer inboundRingBuffer,
            BitfinexParser parser,
            int fragmentLimit,
            ErrorHandler errorHandler,
            GatewayMetrics metrics) {
        this.orderCommandReceiver = Objects.requireNonNull(orderCommandReceiver, "orderCommandReceiver");
        this.inboundRingBuffer = Objects.requireNonNull(inboundRingBuffer, "inboundRingBuffer");
        this.parser = Objects.requireNonNull(parser, "parser");
        this.fragmentLimit = fragmentLimit;
        this.errorHandler = Objects.requireNonNull(errorHandler, "errorHandler");
        this.metrics = Objects.requireNonNull(metrics, "metrics");
    }

    @Override
    public int doWork() {
        return orderCommandReceiver.poll(fragmentLimit) + inboundRingBuffer.read(processor);
    }

    @Override
    public void onClose() {
        orderCommandReceiver.close();
    }

    @Override
    public String roleName() {
        return "gateway-out";
    }

    private void process(int recordType, MutableDirectBuffer buffer, int index, int length) {
        try {
            switch (recordType) {
                case BitfinexRecordType.MESSAGE -> parser.parse(buffer, index, length);
                // a new connection must be authenticated again
                case BitfinexRecordType.CONNECTED, BitfinexRecordType.DISCONNECTED -> metrics.authenticated(false);
                default -> { }
            }
        } catch (Exception e) {
            errorHandler.onError(e);
        }
    }
}
