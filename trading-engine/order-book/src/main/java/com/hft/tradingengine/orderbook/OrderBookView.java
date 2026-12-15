package com.hft.tradingengine.orderbook;

import java.util.NoSuchElementException;
import java.util.function.Consumer;

import com.hft.tradingengine.orderbook.model.OrderView;
import com.hft.tradingengine.orderbook.model.PriceLevelView;
import com.hft.tradingengine.orderbook.model.Side;

public interface OrderBookView {
    long NULL_PRICE = Long.MIN_VALUE;

    OrderView getOrder(long orderId) throws NoSuchElementException;

    PriceLevelView getPriceLevel(long price, Side side) throws NoSuchElementException;
    
    long getBestBid();

    long getBestAsk();

    long getTotalOrderCount();

    void forEachPriceLevel(Side side, Consumer<PriceLevelView> consumer);
}
