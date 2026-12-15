package com.hft.tradingengine.orderbook;

public final class PriceLevel {
    final long price;
    long quantity;
    int orderCount;

    PriceLevel(long price, long quantity, int orderCount) {
        this.price = price;
        this.quantity = quantity;
        this.orderCount = orderCount;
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
