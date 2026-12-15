package com.hft.tradingengine.orderbook;

public final class PriceLevel {
    long price;
    long quantity;
    int orderCount;

    PriceLevel init(long price) {
        this.price = price;
        this.quantity = 0;
        this.orderCount = 0;
        return this;
    }

    public long getPrice() {
        return price;
    }

    public long getQuantity() {
        return quantity;
    }

    public int getOrderCount() {
        return orderCount;
    }
}
