package com.hft.tradingengine.marketdata;

import java.util.Objects;

import org.agrona.concurrent.AgentRunner;
import org.springframework.context.SmartLifecycle;

public final class MarketDataRunner implements SmartLifecycle {

    private final AgentRunner agentRunner;
    private volatile boolean running;

    public MarketDataRunner(AgentRunner agentRunner) {
        this.agentRunner = Objects.requireNonNull(agentRunner, "agentRunner");
    }

    @Override
    public void start() {
        AgentRunner.startOnThread(agentRunner);
        running = true;
    }

    @Override
    public void stop() {
        agentRunner.close();
        running = false;
    }

    @Override
    public boolean isRunning() {
        return running;
    }
}
