package com.hft.tradingengine.marketdata;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import com.hft.strategy.Direction;
import com.hft.strategy.SignalListener;

public final class LoggingSignalListener implements SignalListener {

    private static final Logger LOGGER = LoggerFactory.getLogger(LoggingSignalListener.class);

    @Override
    public void onSignal(long instrumentId, Direction direction, double strength) {
        LOGGER.info("Signal instrumentId={} direction={} strength={}", instrumentId, direction, strength);
    }
}
