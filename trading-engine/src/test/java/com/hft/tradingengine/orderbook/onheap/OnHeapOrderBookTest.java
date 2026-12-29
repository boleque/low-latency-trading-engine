package com.hft.tradingengine.orderbook.onheap;

import org.junit.jupiter.api.Test;

import com.hft.tradingengine.orderbook.OperationResult;
import com.hft.tradingengine.orderbook.OrderBook;
import com.hft.tradingengine.orderbook.OrderBookContractTest;
import com.hft.tradingengine.orderbook.Side;

import static com.hft.tradingengine.orderbook.OrderBook.NULL_PRICE;
import static org.junit.jupiter.api.Assertions.assertAll;
import static org.junit.jupiter.api.Assertions.assertEquals;

public class OnHeapOrderBookTest extends OrderBookContractTest {

    private static final long ORDER_ID = 1L;
    private static final long PRICE = 1000L;
    private static final long QUANTITY = 20L;

    @Override
    protected OrderBook createOrderBook(int orderCapacity, int priceLevelCapacity, int linearSearchLevels) {
        return new OnHeapOrderBook(orderCapacity, priceLevelCapacity, linearSearchLevels);
    }

    @Test
    void shouldWorkWithoutPreallocatedObjects() {
        OrderBook emptyPoolsOrderBook = new OnHeapOrderBook(0, 0, 8);

        assertEquals(OperationResult.APPLIED, emptyPoolsOrderBook.addOrder(ORDER_ID, PRICE, QUANTITY, Side.BID));
        assertEquals(OperationResult.APPLIED, emptyPoolsOrderBook.deleteOrder(ORDER_ID));
        assertEquals(OperationResult.APPLIED, emptyPoolsOrderBook.addOrder(ORDER_ID + 1, PRICE + 1, QUANTITY + 1, Side.ASK));

        assertAll(
                () -> assertEquals(1L, emptyPoolsOrderBook.getTotalOrderCount()),
                () -> assertEquals(PRICE + 1, emptyPoolsOrderBook.getOrderPrice(ORDER_ID + 1)),
                () -> assertEquals(QUANTITY + 1, emptyPoolsOrderBook.getOrderQuantity(ORDER_ID + 1)),
                () -> assertEquals(Side.ASK, emptyPoolsOrderBook.getOrderSide(ORDER_ID + 1)),
                () -> assertEquals(QUANTITY + 1, emptyPoolsOrderBook.getLevelQuantity(Side.ASK, 0)),
                () -> assertEquals(1, emptyPoolsOrderBook.getLevelOrderCount(Side.ASK, 0)),
                () -> assertEquals(NULL_PRICE, emptyPoolsOrderBook.getBestBid()),
                () -> assertEquals(PRICE + 1, emptyPoolsOrderBook.getBestAsk())
        );
    }
}
