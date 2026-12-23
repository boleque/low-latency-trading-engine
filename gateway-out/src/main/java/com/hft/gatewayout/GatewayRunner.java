package com.hft.gatewayout;

import java.util.Objects;

import org.agrona.concurrent.AgentRunner;
import org.springframework.context.SmartLifecycle;

public final class GatewayRunner implements SmartLifecycle {

    private final AgentRunner agentRunner;
    private final int phase;
    private volatile boolean running;

    public GatewayRunner(AgentRunner agentRunner, int phase) {
        this.agentRunner = Objects.requireNonNull(agentRunner, "agentRunner");
        this.phase = phase;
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

    @Override
    public int getPhase() {
        return phase;
    }
}
