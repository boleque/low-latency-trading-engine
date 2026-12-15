package com.hft.tradingengine.strategy;

public interface Strategy {
    void onOrderBookUpdate(long instrumentId);
}
