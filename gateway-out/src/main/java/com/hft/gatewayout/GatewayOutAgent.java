package com.hft.gatewayout;

import java.util.Objects;

import org.agrona.concurrent.Agent;
import org.agrona.concurrent.MessageHandler;
import org.agrona.concurrent.ringbuffer.RingBuffer;

import com.hft.transport.MessageReceiver;

public final class GatewayOutAgent implements Agent {

    private final MessageReceiver orderCommandReceiver;
    private final RingBuffer inboundRingBuffer;
    private final int fragmentLimit;
    private final MessageHandler inboundDiscarder = (type, buffer, index, length) -> { };

    public GatewayOutAgent(MessageReceiver orderCommandReceiver, RingBuffer inboundRingBuffer, int fragmentLimit) {
        this.orderCommandReceiver = Objects.requireNonNull(orderCommandReceiver, "orderCommandReceiver");
        this.inboundRingBuffer = Objects.requireNonNull(inboundRingBuffer, "inboundRingBuffer");
        this.fragmentLimit = fragmentLimit;
    }

    @Override
    public int doWork() {
        return orderCommandReceiver.poll(fragmentLimit) + inboundRingBuffer.read(inboundDiscarder);
    }

    @Override
    public void onClose() {
        orderCommandReceiver.close();
    }

    @Override
    public String roleName() {
        return "gateway-out";
    }
}
