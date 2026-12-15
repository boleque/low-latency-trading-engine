package com.hft.transport.aeron;

import java.util.Objects;

import io.aeron.FragmentAssembler;
import io.aeron.Subscription;

import com.hft.transport.api.MessageDecoder;
import com.hft.transport.api.MessageHandler;
import com.hft.transport.api.MessageReceiver;


public final class AeronMessageReceiver<T> implements MessageReceiver<T> {

    private final Subscription subscription;
    private final FragmentAssembler assembler;
    private MessageHandler<T> activeHandler;
    private int messagesRead;

    public AeronMessageReceiver(Subscription subscription, MessageDecoder<T> decoder) {
        this.subscription = Objects.requireNonNull(subscription, "subscription");
        Objects.requireNonNull(decoder, "decoder");
        this.assembler = new FragmentAssembler((buffer, offset, length, header) -> {
            activeHandler.onMessage(decoder.decode(buffer, offset, length));
            messagesRead++;
        });
    }

    @Override
    public int poll(MessageHandler<T> handler, int messageLimit) {
        if (messageLimit < 0) {
            throw new IllegalArgumentException("messageLimit must be non-negative");
        }
        if (activeHandler != null) {
            throw new IllegalStateException("Cannot poll from a message handler");
        }

        activeHandler = Objects.requireNonNull(handler, "handler");
        messagesRead = 0;
        try {
            subscription.poll(assembler, messageLimit);
            return messagesRead;
        } finally {
            activeHandler = null;
        }
    }

    @Override
    public void close() {
        subscription.close();
        assembler.clear();
    }
}
