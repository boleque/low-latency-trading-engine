package com.hft.tradingengine.orderbook;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;

import static com.hft.tradingengine.orderbook.OrderBook.NULL_PRICE;
import static org.junit.jupiter.api.Assertions.assertAll;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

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

        assertAll(
                () -> assertTrue(orderBook.containsOrder(ORDER_ID)),
                () -> assertEquals(PRICE, orderBook.getOrderPrice(ORDER_ID)),
                () -> assertEquals(QUANTITY, orderBook.getOrderQuantity(ORDER_ID)),
                () -> assertEquals(side, orderBook.getOrderSide(ORDER_ID)),
                () -> assertEquals(1, orderBook.getDepth(side)),
                () -> assertEquals(PRICE, orderBook.getLevelPrice(side, 0)),
                () -> assertEquals(QUANTITY, orderBook.getLevelQuantity(side, 0)),
                () -> assertEquals(1, orderBook.getLevelOrderCount(side, 0)),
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

        assertAll(
                () -> assertEquals(newQuantity, orderBook.getOrderQuantity(ORDER_ID)),
                () -> assertEquals(newQuantity, orderBook.getLevelQuantity(Side.BID, 0))
        );
    }

    @Test
    void shouldSuccessfullyDeleteOrder() {
        orderBook.addOrder(ORDER_ID, PRICE, QUANTITY, Side.ASK);
        assertTrue(orderBook.containsOrder(ORDER_ID));

        orderBook.deleteOrder(ORDER_ID);

        assertFalse(orderBook.containsOrder(ORDER_ID));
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

    @ParameterizedTest
    @EnumSource(Side.class)
    void shouldReturnInvalidPriceWhenPriceIsNullPrice(Side side) {
        assertAll(
                () -> assertEquals(OperationResult.INVALID_PRICE, orderBook.addOrder(ORDER_ID, NULL_PRICE, QUANTITY, side)),
                () -> assertFalse(orderBook.containsOrder(ORDER_ID)),
                () -> assertEquals(0, orderBook.getDepth(side))
        );
    }

    @Test
    void shouldRejectNullSideWithoutAddingOrder() {
        assertAll(
                () -> assertEquals(OperationResult.INVALID_SIDE, orderBook.addOrder(ORDER_ID, PRICE, QUANTITY, null)),
                () -> assertThrows(IllegalArgumentException.class,
                        () -> orderBook.getDepth(null))
        );

        assertAll(
                () -> assertFalse(orderBook.containsOrder(ORDER_ID)),
                () -> assertEquals(NULL_PRICE, orderBook.getBestBid()),
                () -> assertEquals(NULL_PRICE, orderBook.getBestAsk())
        );
    }

    @Test
    void shouldReturnUnknownOrderWhenOrderDoesNotExist() {
        assertAll(
                () -> assertFalse(orderBook.containsOrder(ORDER_ID)),
                () -> assertEquals(OperationResult.UNKNOWN_ORDER, orderBook.modifyOrder(ORDER_ID, QUANTITY)),
                () -> assertEquals(OperationResult.UNKNOWN_ORDER, orderBook.deleteOrder(ORDER_ID))
        );
    }

    @Test
    void shouldReturnNullValuesForUnknownOrder() {
        assertAll(
                () -> assertEquals(NULL_PRICE, orderBook.getOrderPrice(ORDER_ID)),
                () -> assertEquals(0L, orderBook.getOrderQuantity(ORDER_ID)),
                () -> assertNull(orderBook.getOrderSide(ORDER_ID))
        );
    }

    @ParameterizedTest
    @EnumSource(Side.class)
    void shouldReturnLevelsFromBestToWorst(Side side) {
        long better = side == Side.BID ? PRICE + 1 : PRICE - 1;
        long worse = side == Side.BID ? PRICE - 1 : PRICE + 1;
        orderBook.addOrder(ORDER_ID, PRICE, QUANTITY, side);
        orderBook.addOrder(ORDER_ID + 1, worse, QUANTITY + 1, side);
        orderBook.addOrder(ORDER_ID + 2, better, QUANTITY + 2, side);
        orderBook.addOrder(ORDER_ID + 3, better, QUANTITY + 3, side);

        assertAll(
                () -> assertEquals(3, orderBook.getDepth(side)),
                () -> assertEquals(better, orderBook.getLevelPrice(side, 0)),
                () -> assertEquals(2 * QUANTITY + 5, orderBook.getLevelQuantity(side, 0)),
                () -> assertEquals(2, orderBook.getLevelOrderCount(side, 0)),
                () -> assertEquals(PRICE, orderBook.getLevelPrice(side, 1)),
                () -> assertEquals(QUANTITY, orderBook.getLevelQuantity(side, 1)),
                () -> assertEquals(1, orderBook.getLevelOrderCount(side, 1)),
                () -> assertEquals(worse, orderBook.getLevelPrice(side, 2)),
                () -> assertEquals(QUANTITY + 1, orderBook.getLevelQuantity(side, 2)),
                () -> assertEquals(1, orderBook.getLevelOrderCount(side, 2))
        );
    }

    @ParameterizedTest
    @EnumSource(Side.class)
    void shouldReturnNullValuesForLevelOutsideDepth(Side side) {
        orderBook.addOrder(ORDER_ID, PRICE, QUANTITY, side);

        assertAll(
                () -> assertEquals(NULL_PRICE, orderBook.getLevelPrice(side, 1)),
                () -> assertEquals(0L, orderBook.getLevelQuantity(side, 1)),
                () -> assertEquals(0, orderBook.getLevelOrderCount(side, 1)),
                () -> assertEquals(NULL_PRICE, orderBook.getLevelPrice(side, -1)),
                () -> assertEquals(0L, orderBook.getLevelQuantity(side, -1)),
                () -> assertEquals(0, orderBook.getLevelOrderCount(side, -1))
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
                () -> assertEquals(QUANTITY + secondQuantity, orderBook.getLevelQuantity(side, 0)),
                () -> assertEquals(2, orderBook.getLevelOrderCount(side, 0))
        );

        orderBook.modifyOrder(ORDER_ID, newQuantity);

        assertAll(
                () -> assertEquals(newQuantity, orderBook.getOrderQuantity(ORDER_ID)),
                () -> assertEquals(secondQuantity, orderBook.getOrderQuantity(secondOrderId)),
                () -> assertEquals(newQuantity + secondQuantity, orderBook.getLevelQuantity(side, 0)),
                () -> assertEquals(2, orderBook.getLevelOrderCount(side, 0))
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
                () -> assertFalse(orderBook.containsOrder(ORDER_ID)),
                () -> assertEquals(secondQuantity, orderBook.getOrderQuantity(secondOrderId)),
                () -> assertEquals(1, orderBook.getDepth(side)),
                () -> assertEquals(secondQuantity, orderBook.getLevelQuantity(side, 0)),
                () -> assertEquals(1, orderBook.getLevelOrderCount(side, 0)),
                () -> assertEquals(side == Side.BID ? PRICE : NULL_PRICE, orderBook.getBestBid()),
                () -> assertEquals(side == Side.ASK ? PRICE : NULL_PRICE, orderBook.getBestAsk())
        );

        orderBook.deleteOrder(secondOrderId);

        assertAll(
                () -> assertFalse(orderBook.containsOrder(secondOrderId)),
                () -> assertEquals(0, orderBook.getDepth(side)),
                () -> assertEquals(NULL_PRICE, orderBook.getBestBid()),
                () -> assertEquals(NULL_PRICE, orderBook.getBestAsk())
        );
    }

    @Test
    void shouldClearOrdersAndLevelsAndAcceptNewOrders() {
        orderBook.addOrder(ORDER_ID, PRICE, QUANTITY, Side.BID);
        orderBook.addOrder(ORDER_ID + 1, PRICE - 1, QUANTITY, Side.BID);
        orderBook.addOrder(ORDER_ID + 2, PRICE + 1, QUANTITY, Side.ASK);

        orderBook.clear();

        assertAll(
                () -> assertEquals(0L, orderBook.getTotalOrderCount()),
                () -> assertFalse(orderBook.containsOrder(ORDER_ID)),
                () -> assertEquals(0, orderBook.getDepth(Side.BID)),
                () -> assertEquals(0, orderBook.getDepth(Side.ASK)),
                () -> assertEquals(NULL_PRICE, orderBook.getBestBid()),
                () -> assertEquals(NULL_PRICE, orderBook.getBestAsk())
        );

        assertEquals(OperationResult.APPLIED, orderBook.addOrder(ORDER_ID, PRICE, QUANTITY * 2, Side.ASK));
        assertAll(
                () -> assertEquals(1L, orderBook.getTotalOrderCount()),
                () -> assertEquals(PRICE, orderBook.getBestAsk()),
                () -> assertEquals(QUANTITY * 2, orderBook.getLevelQuantity(Side.ASK, 0)),
                () -> assertEquals(1, orderBook.getLevelOrderCount(Side.ASK, 0)),
                () -> assertEquals(NULL_PRICE, orderBook.getBestBid())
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
