package com.hft.tradingengine.marketdata;

import org.agrona.concurrent.BackoffIdleStrategy;
import org.agrona.concurrent.BusySpinIdleStrategy;
import org.agrona.concurrent.IdleStrategy;
import org.agrona.concurrent.SleepingMillisIdleStrategy;
import org.agrona.concurrent.YieldingIdleStrategy;

public enum IdleStrategyType {
    BUSY_SPIN,
    YIELDING,
    BACKOFF,
    SLEEPING;

    public IdleStrategy create() {
        return switch (this) {
            case BUSY_SPIN -> new BusySpinIdleStrategy();
            case YIELDING -> new YieldingIdleStrategy();
            case BACKOFF -> new BackoffIdleStrategy();
            case SLEEPING -> new SleepingMillisIdleStrategy(1);
        };
    }
}
