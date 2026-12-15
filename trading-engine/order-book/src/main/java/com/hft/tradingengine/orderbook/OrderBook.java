package com.hft.tradingengine.orderbook;

import java.util.NoSuchElementException;
import java.util.function.Consumer;

public interface OrderBook {
    long NULL_PRICE = Long.MIN_VALUE;

    Order getOrder(long orderId) throws NoSuchElementException;

    PriceLevel getPriceLevel(long price, Side side) throws NoSuchElementException;

    long getBestBid();

    long getBestAsk();

    long getTotalOrderCount();

    void forEachPriceLevel(Side side, Consumer<PriceLevel> consumer);

    void addOrder(long orderId, long price, long quantity, Side side);

    /** @throws NoSuchElementException if the order does not exist */
    void modifyOrder(long orderId, long newQuantity);

    /** @throws NoSuchElementException if the order does not exist */
    void deleteOrder(long orderId);
}
