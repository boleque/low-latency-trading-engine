package com.hft.tradingengine.orderbook;

@FunctionalInterface
public interface OrderBookFactory {
    OrderBook create();
}
