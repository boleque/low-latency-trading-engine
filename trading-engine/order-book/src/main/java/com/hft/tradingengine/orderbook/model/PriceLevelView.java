package com.hft.tradingengine.orderbook.model;

public interface PriceLevelView {
    long getPrice();

    long getQuantity();

    int getOrderCount();
}
