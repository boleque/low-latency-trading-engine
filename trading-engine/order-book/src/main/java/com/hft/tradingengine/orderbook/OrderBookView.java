package com.hft.tradingengine.orderbook;

import java.util.NoSuchElementException;
import java.util.function.Consumer;

public interface OrderBookView {
    long NULL_PRICE = Long.MIN_VALUE;

    Order getOrder(long orderId) throws NoSuchElementException;

    PriceLevel getPriceLevel(long price, Side side) throws NoSuchElementException;
    
    long getBestBid();

    long getBestAsk();

    long getTotalOrderCount();

    void forEachPriceLevel(Side side, Consumer<PriceLevel> consumer);
}
