package com.hft.tradingengine.orderbook;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Getter;
import lombok.Setter;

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
