package com.hft.tradingengine.marketdata;

import java.util.Objects;

import org.agrona.concurrent.Agent;

import com.hft.transport.api.MessageReceiver;

public final class MarketDataAgent implements Agent {

    private final MessageReceiver receiver;
    private final int fragmentLimit;

    public MarketDataAgent(MessageReceiver receiver, int fragmentLimit) {
        this.receiver = Objects.requireNonNull(receiver, "receiver");
        if (fragmentLimit <= 0) {
            throw new IllegalArgumentException("fragmentLimit must be positive");
        }
        this.fragmentLimit = fragmentLimit;
    }

    @Override
    public int doWork() {
        return receiver.poll(fragmentLimit);
    }

    @Override
    public void onClose() {
        receiver.close();
    }

    @Override
    public String roleName() {
        return "market-data";
    }
}
