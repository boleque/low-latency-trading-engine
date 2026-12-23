package com.hft.gatewayout;

import java.util.Objects;

import org.springframework.context.SmartLifecycle;

import com.hft.exchangeconnector.ExchangeWebSocket;

public final class BitfinexWebSocketRunner implements SmartLifecycle {

    private final ExchangeWebSocket client;
    private final int phase;
    private volatile boolean running;

    public BitfinexWebSocketRunner(ExchangeWebSocket client, int phase) {
        this.client = Objects.requireNonNull(client, "client");
        this.phase = phase;
    }

    @Override
    public void start() {
        client.start();
        running = true;
    }

    @Override
    public void stop() {
        client.stop();
        running = false;
    }

    @Override
    public boolean isRunning() {
        return running;
    }

    @Override
    public int getPhase() {
        return phase;
    }
}
