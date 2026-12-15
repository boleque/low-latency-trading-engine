package com.hft.tradingengine.orderbook;

public interface PriceLevelConsumer {
    void accept(Side side, long price);
}
