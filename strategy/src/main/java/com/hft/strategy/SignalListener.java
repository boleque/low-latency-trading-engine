package com.hft.strategy;

public interface SignalListener {
    void onSignal(long instrumentId, Direction direction, double strength, long bestBidPrice, long bestAskPrice);
}
