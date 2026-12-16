package com.hft.orderbook;

@FunctionalInterface
public interface OrderBookFactory {
    OrderBook create();
}
