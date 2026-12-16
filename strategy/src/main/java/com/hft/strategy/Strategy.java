package com.hft.strategy;

public interface Strategy {
    void onOrderBookUpdate(long instrumentId);
}
