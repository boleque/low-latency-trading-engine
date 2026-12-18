package com.hft.tradingengine.marketdata;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import com.hft.tradingengine.strategy.Direction;
import com.hft.tradingengine.strategy.SignalListener;

public final class LoggingSignalListener implements SignalListener {

    private static final Logger LOGGER = LoggerFactory.getLogger(LoggingSignalListener.class);

    @Override
    public void onSignal(long instrumentId, Direction direction, double strength, long bestBidPrice, long bestAskPrice) {
        LOGGER.info("Signal instrumentId={} direction={} strength={} bestBidPrice={} bestAskPrice={}",
                instrumentId, direction, strength, bestBidPrice, bestAskPrice);
    }
}
