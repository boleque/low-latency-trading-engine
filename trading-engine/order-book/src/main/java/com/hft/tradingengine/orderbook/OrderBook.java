package com.hft.tradingengine.orderbook;

import java.util.NoSuchElementException;

import com.hft.tradingengine.orderbook.model.Side;

public interface OrderBook extends OrderBookView {
    void addOrder(long orderId, long price, long quantity, Side side);


    /** @throws NoSuchElementException if the order does not exist */
    void modifyOrder(long orderId, long newQuantity);

    /** @throws NoSuchElementException if the order does not exist */
    void deleteOrder(long orderId);
}
