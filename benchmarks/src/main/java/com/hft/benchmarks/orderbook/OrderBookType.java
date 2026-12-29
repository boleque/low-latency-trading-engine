package com.hft.benchmarks.orderbook;

import com.hft.tradingengine.orderbook.OrderBook;
import com.hft.tradingengine.orderbook.offheap.OffHeapOrderBook;
import com.hft.tradingengine.orderbook.onheap.OnHeapOrderBook;

/** Implementation of the order book to measure. */
public enum OrderBookType {
    ON_HEAP {
        @Override
        OrderBook create(int orderCapacity, int priceLevelCapacity, int linearSearchLevels) {
            return new OnHeapOrderBook(orderCapacity, priceLevelCapacity, linearSearchLevels);
        }
    },
    OFF_HEAP {
        @Override
        OrderBook create(int orderCapacity, int priceLevelCapacity, int linearSearchLevels) {
            return new OffHeapOrderBook(orderCapacity, priceLevelCapacity, linearSearchLevels);
        }
    };

    abstract OrderBook create(int orderCapacity, int priceLevelCapacity, int linearSearchLevels);
}
