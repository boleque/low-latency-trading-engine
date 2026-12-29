package com.hft.tradingengine.orderbook.offheap;

import java.util.Random;

import org.junit.jupiter.api.Test;

import com.hft.tradingengine.orderbook.OrderBook;
import com.hft.tradingengine.orderbook.OrderBookContractTest;
import com.hft.tradingengine.orderbook.Side;
import com.hft.tradingengine.orderbook.onheap.OnHeapOrderBook;

import static org.junit.jupiter.api.Assertions.assertEquals;

public class OffHeapOrderBookTest extends OrderBookContractTest {

    @Override
    protected OrderBook createOrderBook(int orderCapacity, int priceLevelCapacity, int linearSearchLevels) {
        return new OffHeapOrderBook(orderCapacity, priceLevelCapacity, linearSearchLevels);
    }

    /** The same random operations, invalid ones too, are applied to both books, and they must always be equal. */
    @Test
    void shouldBehaveLikeOnHeapOrderBook() {
        int orders = 100;
        OrderBook expected = new OnHeapOrderBook(orders, orders, 4);
        OrderBook actual = createOrderBook(orders, orders, 4);
        Random random = new Random(42);

        for (int step = 0; step < 20_000; step++) {
            long orderId = random.nextInt(orders);
            long quantity = random.nextInt(50);
            switch (random.nextInt(5)) {
                case 0, 1 -> {
                    long price = 1_000 + random.nextInt(40);
                    Side side = random.nextBoolean() ? Side.BID : Side.ASK;
                    assertEquals(
                            expected.addOrder(orderId, price, quantity, side),
                            actual.addOrder(orderId, price, quantity, side));
                }
                case 2 -> assertEquals(
                        expected.modifyOrder(orderId, quantity), actual.modifyOrder(orderId, quantity));
                default -> assertEquals(expected.deleteOrder(orderId), actual.deleteOrder(orderId));
            }
            if (step % 5_000 == 4_999) {
                expected.clear();
                actual.clear();
            }
            assertSameBooks(expected, actual, orders);
        }
    }

    private static void assertSameBooks(OrderBook expected, OrderBook actual, int orders) {
        assertEquals(expected.getTotalOrderCount(), actual.getTotalOrderCount());
        assertEquals(expected.getBestBid(), actual.getBestBid());
        assertEquals(expected.getBestAsk(), actual.getBestAsk());
        for (Side side : Side.values()) {
            assertEquals(expected.getDepth(side), actual.getDepth(side));
            for (int level = 0; level < expected.getDepth(side); level++) {
                assertEquals(expected.getLevelPrice(side, level), actual.getLevelPrice(side, level));
                assertEquals(expected.getLevelQuantity(side, level), actual.getLevelQuantity(side, level));
                assertEquals(expected.getLevelOrderCount(side, level), actual.getLevelOrderCount(side, level));
            }
        }
        for (long orderId = 0; orderId < orders; orderId++) {
            assertEquals(expected.containsOrder(orderId), actual.containsOrder(orderId));
            assertEquals(expected.getOrderPrice(orderId), actual.getOrderPrice(orderId));
            assertEquals(expected.getOrderQuantity(orderId), actual.getOrderQuantity(orderId));
            assertEquals(expected.getOrderSide(orderId), actual.getOrderSide(orderId));
        }
    }
}
