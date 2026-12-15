package com.hft.tradingengine.orderbook.model;

public interface OrderView {
    long getOrderId();

    long getPrice();

    Side getSide();

    long getQuantity();
}
