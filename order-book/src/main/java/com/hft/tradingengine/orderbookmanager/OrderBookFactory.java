package com.hft.tradingengine.orderbookmanager;

import com.hft.tradingengine.orderbook.OrderBook;

@FunctionalInterface
public interface OrderBookFactory {
    OrderBook create();
}
