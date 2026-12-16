package com.hft.tradingengine.orderbookmanager.model;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Getter;
import lombok.Setter;

import com.hft.tradingengine.orderbook.OrderBook;

@Getter
@Setter
@Builder
@AllArgsConstructor 
public class OrderBookContext {
    private final OrderBook orderBook;
    private OrderBookState state;
    private long lastSequenceNumber;
    private long expectedOrderCount;
}
