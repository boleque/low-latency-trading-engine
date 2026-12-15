package com.hft.tradingengine.orderbook;

public final class Order {
    private final long orderId;
    private final Side side;
    final PriceLevel level;
    long quantity;

    Order(long orderId, Side side, PriceLevel level, long quantity) {
        this.orderId = orderId;
        this.side = side;
        this.level = level;
        this.quantity = quantity;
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
