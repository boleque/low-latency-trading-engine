package com.hft.tradingengine.orderbook.onheap;

import com.hft.tradingengine.orderbook.Side;

final class Order {
    private long orderId;
    private Side side;
    PriceLevel level;
    long quantity;

    Order init(long orderId, Side side, PriceLevel level, long quantity) {
        this.orderId = orderId;
        this.side = side;
        this.level = level;
        this.quantity = quantity;
        return this;
    }

    public long getOrderId() {
        return orderId;
    }

    public long getPrice() {
        return level.price;
    }

    public Side getSide() {
        return side;
    }

    public long getQuantity() {
        return quantity;
    }
}
