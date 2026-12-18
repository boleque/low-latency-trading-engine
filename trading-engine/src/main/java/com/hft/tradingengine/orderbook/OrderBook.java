package com.hft.tradingengine.orderbook;

public interface OrderBook {
    long NULL_PRICE = Long.MIN_VALUE;

    long getBestBid();

    long getBestAsk();

    int getDepth(Side side);

    long getLevelPrice(Side side, int level);

    long getLevelQuantity(Side side, int level);

    int getLevelOrderCount(Side side, int level);

    boolean containsOrder(long orderId);

    long getOrderPrice(long orderId);

    long getOrderQuantity(long orderId);

    Side getOrderSide(long orderId);

    long getTotalOrderCount();

    OperationResult addOrder(long orderId, long price, long quantity, Side side);

    OperationResult modifyOrder(long orderId, long newQuantity);

    OperationResult deleteOrder(long orderId);

    void clear();
}
