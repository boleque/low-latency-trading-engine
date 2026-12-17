package com.hft.gatewayin;

import java.util.Objects;

import org.springframework.context.SmartLifecycle;

import com.hft.gatewayin.acl.coinbase.CoinbaseWebSocketClient;

public final class CoinbaseWebSocketRunner implements SmartLifecycle {

    private final CoinbaseWebSocketClient client;
    private final int phase;
    private volatile boolean running;

    public CoinbaseWebSocketRunner(CoinbaseWebSocketClient client, int phase) {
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
