package com.hft.transport;

import java.util.Objects;

import io.aeron.FragmentAssembler;
import io.aeron.Subscription;

public final class AeronMessageReceiver implements MessageReceiver {

    private final Subscription subscription;
    private final FragmentAssembler assembler;

    public AeronMessageReceiver(Subscription subscription, MessageHandler handler) {
        this.subscription = Objects.requireNonNull(subscription, "subscription");
        Objects.requireNonNull(handler, "handler");
        this.assembler = new FragmentAssembler(
                (buffer, offset, length, header) -> handler.onMessage(buffer, offset, length));
    }

    @Override
    public int poll(int fragmentLimit) {
        if (fragmentLimit < 0) {
            throw new IllegalArgumentException("fragmentLimit must be non-negative");
        }
        return subscription.poll(assembler, fragmentLimit);
    }

    @Override
    public void close() {
        subscription.close();
        assembler.clear();
    }
}
