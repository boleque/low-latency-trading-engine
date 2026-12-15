package com.hft.tradingengine.orderbook;

import java.util.NoSuchElementException;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;

import static com.hft.tradingengine.orderbook.OrderBook.NULL_PRICE;
import static org.junit.jupiter.api.Assertions.assertAll;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertThrows;

public class OnHeapOrderBookTest {

    private static final long ORDER_ID = 1L;
    private static final long PRICE = 1000L;
    private static final long QUANTITY = 20L;

    private final OrderBook orderBook = new OnHeapOrderBook(16, 16, 8);

    @Test
    void shouldReturnZeroBestPricesForEmptyBook() {
        assertAll(
                () -> assertEquals(NULL_PRICE, orderBook.getBestBid()),
                () -> assertEquals(NULL_PRICE, orderBook.getBestAsk())
        );
    }

    @ParameterizedTest(name = "should successfully add {0} order")
    @EnumSource(Side.class)
    void shouldSuccessfullyAddOrder(Side side) {
        orderBook.addOrder(ORDER_ID, PRICE, QUANTITY, side);
        Order addedOrder = orderBook.getOrder(ORDER_ID);

        assertAll(
                () -> assertEquals(ORDER_ID, addedOrder.getOrderId()),
                () -> assertEquals(PRICE, addedOrder.getPrice()),
                () -> assertEquals(QUANTITY, addedOrder.getQuantity()),
                () -> assertEquals(side, addedOrder.getSide()),
                () -> assertEquals(1, orderBook.getPriceLevel(PRICE, side).getOrderCount()),
                () -> assertEquals(side == Side.BID ? PRICE : NULL_PRICE, orderBook.getBestBid()),
                () -> assertEquals(side == Side.ASK ? PRICE : NULL_PRICE, orderBook.getBestAsk())
        );
    }

    @Test
    void shouldSuccessfullyModifyExistingOrder() {
        long price = 100L;
        long quantity = 100L;
        long newQuantity = 50L;

        orderBook.addOrder(ORDER_ID, price, quantity, Side.BID);

        orderBook.modifyOrder(ORDER_ID, newQuantity);
        Order order = orderBook.getOrder(ORDER_ID);
        PriceLevel modifiedPriceLevel = orderBook.getPriceLevel(price, Side.BID);

        assertAll(
                () -> assertEquals(newQuantity, order.getQuantity()),
                () -> assertEquals(newQuantity, modifiedPriceLevel.getQuantity())
        );
    }

    @Test
    void shouldSuccessfullyDeleteOrder() {
        orderBook.addOrder(ORDER_ID, PRICE, QUANTITY, Side.ASK);
        assertNotNull(orderBook.getOrder(ORDER_ID));

        orderBook.deleteOrder(ORDER_ID);

        assertThrows(NoSuchElementException.class, () -> orderBook.getOrder(ORDER_ID));
    }

    @Test
    void shouldReturnDuplicateOrderWhenOrderAlreadyExists() {
        orderBook.addOrder(ORDER_ID, PRICE, QUANTITY, Side.ASK);

        assertEquals(OperationResult.DUPLICATE_ORDER, orderBook.addOrder(ORDER_ID, PRICE, QUANTITY, Side.ASK));
    }

    @Test
    void shouldReturnInvalidQuantityWhenOrderQuantityIsNegative() {
        assertEquals(OperationResult.INVALID_QUANTITY, orderBook.addOrder(ORDER_ID, PRICE, -QUANTITY, Side.BID));
    }

    @Test
    void shouldRejectNullSideWithoutAddingOrder() {
        assertAll(
                () -> assertThrows(IllegalArgumentException.class,
                        () -> orderBook.addOrder(ORDER_ID, PRICE, QUANTITY, null)),
                () -> assertThrows(IllegalArgumentException.class,
                        () -> orderBook.getPriceLevel(PRICE, null))
        );

        assertAll(
                () -> assertThrows(NoSuchElementException.class, () -> orderBook.getOrder(ORDER_ID)),
                () -> assertEquals(NULL_PRICE, orderBook.getBestBid()),
                () -> assertEquals(NULL_PRICE, orderBook.getBestAsk())
        );
    }

    @Test
    void shouldReturnUnknownOrderWhenOrderDoesNotExist() {
        assertAll(
                () -> assertThrows(NoSuchElementException.class, () -> orderBook.getOrder(ORDER_ID)),
                () -> assertEquals(OperationResult.UNKNOWN_ORDER, orderBook.modifyOrder(ORDER_ID, QUANTITY)),
                () -> assertEquals(OperationResult.UNKNOWN_ORDER, orderBook.deleteOrder(ORDER_ID))
        );
    }

    @ParameterizedTest
    @EnumSource(Side.class)
    void shouldReturnLiveOrderAndPriceLevel(Side side) {
        orderBook.addOrder(ORDER_ID, PRICE, QUANTITY, side);
        Order order = orderBook.getOrder(ORDER_ID);
        PriceLevel priceLevel = orderBook.getPriceLevel(PRICE, side);

        orderBook.modifyOrder(ORDER_ID, 10L);

        assertAll(
                () -> assertEquals(10L, order.getQuantity()),
                () -> assertEquals(10L, priceLevel.getQuantity()),
                () -> assertEquals(1, priceLevel.getOrderCount())
        );
    }

    @ParameterizedTest
    @EnumSource(Side.class)
    void shouldModifyOnlyTargetOrderQuantityOnSharedPriceLevel(Side side) {
        long secondOrderId = 2L;
        long secondQuantity = 30L;
        long newQuantity = 10L;
        orderBook.addOrder(ORDER_ID, PRICE, QUANTITY, side);
        orderBook.addOrder(secondOrderId, PRICE, secondQuantity, side);

        assertAll(
                () -> assertEquals(QUANTITY + secondQuantity, orderBook.getPriceLevel(PRICE, side).getQuantity()),
                () -> assertEquals(2, orderBook.getPriceLevel(PRICE, side).getOrderCount())
        );

        orderBook.modifyOrder(ORDER_ID, newQuantity);

        assertAll(
                () -> assertEquals(newQuantity, orderBook.getOrder(ORDER_ID).getQuantity()),
                () -> assertEquals(secondQuantity, orderBook.getOrder(secondOrderId).getQuantity()),
                () -> assertEquals(newQuantity + secondQuantity,
                        orderBook.getPriceLevel(PRICE, side).getQuantity()),
                () -> assertEquals(2, orderBook.getPriceLevel(PRICE, side).getOrderCount())
        );
    }

    @ParameterizedTest
    @EnumSource(Side.class)
    void shouldKeepPriceLevelUntilLastOrderIsDeleted(Side side) {
        long secondOrderId = 2L;
        long secondQuantity = 30L;
        orderBook.addOrder(ORDER_ID, PRICE, QUANTITY, side);
        orderBook.addOrder(secondOrderId, PRICE, secondQuantity, side);

        orderBook.deleteOrder(ORDER_ID);

        assertAll(
                () -> assertThrows(NoSuchElementException.class, () -> orderBook.getOrder(ORDER_ID)),
                () -> assertEquals(secondQuantity, orderBook.getOrder(secondOrderId).getQuantity()),
                () -> assertEquals(secondQuantity, orderBook.getPriceLevel(PRICE, side).getQuantity()),
                () -> assertEquals(1, orderBook.getPriceLevel(PRICE, side).getOrderCount()),
                () -> assertEquals(side == Side.BID ? PRICE : NULL_PRICE, orderBook.getBestBid()),
                () -> assertEquals(side == Side.ASK ? PRICE : NULL_PRICE, orderBook.getBestAsk())
        );

        orderBook.deleteOrder(secondOrderId);

        assertAll(
                () -> assertThrows(NoSuchElementException.class, () -> orderBook.getOrder(secondOrderId)),
                () -> assertThrows(NoSuchElementException.class, () -> orderBook.getPriceLevel(PRICE, side)),
                () -> assertEquals(NULL_PRICE, orderBook.getBestBid()),
                () -> assertEquals(NULL_PRICE, orderBook.getBestAsk())
        );
    }

    @Test
    void shouldWorkWithoutPreallocatedObjects() {
        OrderBook emptyPoolsOrderBook = new OnHeapOrderBook(0, 0, 8);

        assertEquals(OperationResult.APPLIED, emptyPoolsOrderBook.addOrder(ORDER_ID, PRICE, QUANTITY, Side.BID));
        assertEquals(OperationResult.APPLIED, emptyPoolsOrderBook.deleteOrder(ORDER_ID));
        assertEquals(OperationResult.APPLIED, emptyPoolsOrderBook.addOrder(ORDER_ID + 1, PRICE + 1, QUANTITY + 1, Side.ASK));

        assertAll(
                () -> assertEquals(1L, emptyPoolsOrderBook.getTotalOrderCount()),
                () -> assertEquals(PRICE + 1, emptyPoolsOrderBook.getOrder(ORDER_ID + 1).getPrice()),
                () -> assertEquals(QUANTITY + 1, emptyPoolsOrderBook.getOrder(ORDER_ID + 1).getQuantity()),
                () -> assertEquals(Side.ASK, emptyPoolsOrderBook.getOrder(ORDER_ID + 1).getSide()),
                () -> assertEquals(QUANTITY + 1, emptyPoolsOrderBook.getPriceLevel(PRICE + 1, Side.ASK).getQuantity()),
                () -> assertEquals(1, emptyPoolsOrderBook.getPriceLevel(PRICE + 1, Side.ASK).getOrderCount()),
                () -> assertEquals(NULL_PRICE, emptyPoolsOrderBook.getBestBid()),
                () -> assertEquals(PRICE + 1, emptyPoolsOrderBook.getBestAsk())
        );
    }
}
