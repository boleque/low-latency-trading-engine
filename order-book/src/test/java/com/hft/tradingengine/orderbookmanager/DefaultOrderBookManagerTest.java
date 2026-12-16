package com.hft.tradingengine.orderbookmanager;

import java.util.NoSuchElementException;

import org.agrona.collections.Long2ObjectHashMap;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.EnumSource;
import org.junit.jupiter.params.provider.ValueSource;

import com.hft.tradingengine.orderbook.OperationResult;
import com.hft.tradingengine.orderbook.OrderBook;
import com.hft.tradingengine.orderbook.OnHeapOrderBook;
import com.hft.tradingengine.orderbook.Side;
import com.hft.tradingengine.orderbookmanager.model.OrderBookContext;
import com.hft.tradingengine.orderbookmanager.model.OrderBookState;

import static com.hft.tradingengine.orderbook.OrderBook.NULL_PRICE;
import static org.junit.jupiter.api.Assertions.assertAll;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNotSame;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

public class DefaultOrderBookManagerTest {

    private static final long INSTRUMENT_ID = 1L;
    private static final long SEQUENCE_NUMBER = 100L;
    private static final long EXPECTED_ORDER_COUNT = 2L;
    private static final long ORDER_ID = 10L;
    private static final long SECOND_ORDER_ID = 11L;
    private static final long NEW_ORDER_ID = 12L;
    private static final long BID_PRICE = 1000L;
    private static final long ASK_PRICE = 1100L;
    private static final long QUANTITY = 20L;

    private Long2ObjectHashMap<OrderBookContext> contextsByInstrumentId;
    private DefaultOrderBookManager orderBookManager;

    @BeforeEach
    void setUp() {
        contextsByInstrumentId = new Long2ObjectHashMap<>();
        orderBookManager = new DefaultOrderBookManager(
                () -> new OnHeapOrderBook(16, 16, 8), contextsByInstrumentId);
    }

    @Test
    void shouldSuccessfullyStartSnapshotSync() {
        // Arrange
        long instrumentId = INSTRUMENT_ID;

        // Act
        orderBookManager.startSnapshotSync(
                instrumentId, SEQUENCE_NUMBER, EXPECTED_ORDER_COUNT);

        // Assert
        OrderBookContext context = contextsByInstrumentId.get(instrumentId);
        assertNotNull(context);
        assertAll(
                () -> assertNotNull(context.getOrderBook()),
                () -> assertEquals(OrderBookState.SYNC_IN_PROGRESS, context.getState()),
                () -> assertEquals(SEQUENCE_NUMBER, context.getLastSequenceNumber()),
                () -> assertEquals(EXPECTED_ORDER_COUNT, context.getExpectedOrderCount())
        );
    }

    @Test
    void shouldSuccessfullyAddSnapshot() {
        orderBookManager.startSnapshotSync(
                INSTRUMENT_ID, SEQUENCE_NUMBER, EXPECTED_ORDER_COUNT);

        orderBookManager.addSnapshot(INSTRUMENT_ID, ORDER_ID, BID_PRICE, QUANTITY, Side.BID);

        OrderBookContext context = contextsByInstrumentId.get(INSTRUMENT_ID);
        OrderBook orderBook = context.getOrderBook();
        assertAll(
                () -> assertEquals(OrderBookState.SYNC_IN_PROGRESS, context.getState()),
                () -> assertEquals(SEQUENCE_NUMBER, context.getLastSequenceNumber()),
                () -> assertEquals(EXPECTED_ORDER_COUNT, context.getExpectedOrderCount()),
                () -> assertEquals(1L, orderBook.getTotalOrderCount()),
                () -> assertEquals(ORDER_ID, orderBook.getOrder(ORDER_ID).getOrderId()),
                () -> assertEquals(BID_PRICE, orderBook.getOrder(ORDER_ID).getPrice()),
                () -> assertEquals(QUANTITY, orderBook.getOrder(ORDER_ID).getQuantity()),
                () -> assertEquals(Side.BID, orderBook.getOrder(ORDER_ID).getSide()),
                () -> assertEquals(QUANTITY, orderBook.getPriceLevel(BID_PRICE, Side.BID).getQuantity()),
                () -> assertEquals(BID_PRICE, orderBook.getBestBid()),
                () -> assertEquals(NULL_PRICE, orderBook.getBestAsk())
        );
    }

    @Test
    void shouldSuccessfullyEndSnapshotSync() {
        startSnapshotWithOrders();

        orderBookManager.endSnapshotSync(INSTRUMENT_ID, SEQUENCE_NUMBER);

        OrderBookContext context = contextsByInstrumentId.get(INSTRUMENT_ID);
        assertAll(
                () -> assertEquals(OrderBookState.LIVE, context.getState()),
                () -> assertEquals(SEQUENCE_NUMBER, context.getLastSequenceNumber()),
                () -> assertEquals(EXPECTED_ORDER_COUNT, context.getExpectedOrderCount()),
                this::assertSnapshotOrdersUnchanged
        );
    }

    @Test
    void shouldSuccessfullyAddOrder() {
        completeSnapshotSync();
        long newPrice = BID_PRICE + 10L;

        orderBookManager.addOrder(
                INSTRUMENT_ID, SEQUENCE_NUMBER + 1, NEW_ORDER_ID, newPrice, QUANTITY, Side.BID);

        OrderBookContext context = contextsByInstrumentId.get(INSTRUMENT_ID);
        OrderBook orderBook = context.getOrderBook();
        assertAll(
                () -> assertEquals(OrderBookState.LIVE, context.getState()),
                () -> assertEquals(SEQUENCE_NUMBER + 1, context.getLastSequenceNumber()),
                () -> assertEquals(3L, orderBook.getTotalOrderCount()),
                () -> assertEquals(NEW_ORDER_ID, orderBook.getOrder(NEW_ORDER_ID).getOrderId()),
                () -> assertEquals(newPrice, orderBook.getOrder(NEW_ORDER_ID).getPrice()),
                () -> assertEquals(QUANTITY, orderBook.getOrder(NEW_ORDER_ID).getQuantity()),
                () -> assertEquals(Side.BID, orderBook.getOrder(NEW_ORDER_ID).getSide()),
                () -> assertEquals(QUANTITY, orderBook.getPriceLevel(newPrice, Side.BID).getQuantity()),
                () -> assertEquals(newPrice, orderBook.getBestBid()),
                () -> assertEquals(ASK_PRICE, orderBook.getBestAsk()),
                () -> assertEquals(QUANTITY, orderBook.getOrder(ORDER_ID).getQuantity()),
                () -> assertEquals(QUANTITY, orderBook.getOrder(SECOND_ORDER_ID).getQuantity())
        );
    }

    @Test
    void shouldSuccessfullyModifyOrder() {
        completeSnapshotSync();
        long newQuantity = 40L;

        orderBookManager.modifyOrder(INSTRUMENT_ID, SEQUENCE_NUMBER + 1, ORDER_ID, newQuantity);

        OrderBookContext context = contextsByInstrumentId.get(INSTRUMENT_ID);
        OrderBook orderBook = context.getOrderBook();
        assertAll(
                () -> assertEquals(OrderBookState.LIVE, context.getState()),
                () -> assertEquals(SEQUENCE_NUMBER + 1, context.getLastSequenceNumber()),
                () -> assertEquals(EXPECTED_ORDER_COUNT, orderBook.getTotalOrderCount()),
                () -> assertEquals(newQuantity, orderBook.getOrder(ORDER_ID).getQuantity()),
                () -> assertEquals(newQuantity, orderBook.getPriceLevel(BID_PRICE, Side.BID).getQuantity()),
                () -> assertEquals(QUANTITY, orderBook.getOrder(SECOND_ORDER_ID).getQuantity()),
                () -> assertEquals(QUANTITY, orderBook.getPriceLevel(ASK_PRICE, Side.ASK).getQuantity()),
                () -> assertEquals(BID_PRICE, orderBook.getBestBid()),
                () -> assertEquals(ASK_PRICE, orderBook.getBestAsk())
        );
    }

    @Test
    void shouldSuccessfullyDeleteOrder() {
        completeSnapshotSync();

        orderBookManager.deleteOrder(INSTRUMENT_ID, SEQUENCE_NUMBER + 1, ORDER_ID);

        OrderBookContext context = contextsByInstrumentId.get(INSTRUMENT_ID);
        OrderBook orderBook = context.getOrderBook();
        assertAll(
                () -> assertEquals(OrderBookState.LIVE, context.getState()),
                () -> assertEquals(SEQUENCE_NUMBER + 1, context.getLastSequenceNumber()),
                () -> assertEquals(1L, orderBook.getTotalOrderCount()),
                () -> assertThrows(NoSuchElementException.class, () -> orderBook.getOrder(ORDER_ID)),
                () -> assertThrows(NoSuchElementException.class,
                        () -> orderBook.getPriceLevel(BID_PRICE, Side.BID)),
                () -> assertEquals(QUANTITY, orderBook.getOrder(SECOND_ORDER_ID).getQuantity()),
                () -> assertEquals(QUANTITY, orderBook.getPriceLevel(ASK_PRICE, Side.ASK).getQuantity()),
                () -> assertEquals(NULL_PRICE, orderBook.getBestBid()),
                () -> assertEquals(ASK_PRICE, orderBook.getBestAsk())
        );
    }

    @Test
    void shouldFailStartSyncBecauseNegativeOrderCount() {
        assertThrows(IllegalArgumentException.class,
                () -> orderBookManager.startSnapshotSync(INSTRUMENT_ID, SEQUENCE_NUMBER, -1L));

        assertTrue(contextsByInstrumentId.isEmpty());
    }

    @Test
    void shouldFailEndSnapShotAndMarkAsOutOfSync() {
        orderBookManager.startSnapshotSync(
                INSTRUMENT_ID, SEQUENCE_NUMBER, EXPECTED_ORDER_COUNT);
        orderBookManager.addSnapshot(INSTRUMENT_ID, ORDER_ID, BID_PRICE, QUANTITY, Side.BID);

        orderBookManager.endSnapshotSync(INSTRUMENT_ID, SEQUENCE_NUMBER);

        OrderBookContext context = contextsByInstrumentId.get(INSTRUMENT_ID);
        assertAll(
                () -> assertEquals(OrderBookState.OUT_OF_SYNC, context.getState()),
                () -> assertEquals(SEQUENCE_NUMBER, context.getLastSequenceNumber()),
                () -> assertEquals(EXPECTED_ORDER_COUNT, context.getExpectedOrderCount()),
                () -> assertEquals(1L, context.getOrderBook().getTotalOrderCount()),
                () -> assertEquals(QUANTITY, context.getOrderBook().getOrder(ORDER_ID).getQuantity()),
                () -> assertEquals(BID_PRICE, context.getOrderBook().getBestBid())
        );
    }

    @ParameterizedTest
    @EnumSource(value = Operation.class, names = {"ADD", "MODIFY", "DELETE"})
    void shouldMarkOutOfSyncWhenIncrementalUpdateArrivesDuringSnapshotSync(Operation operation) {
        startSnapshotWithOrders();

        applyOperation(operation, INSTRUMENT_ID, SEQUENCE_NUMBER + 1);

        assertOutOfSyncWithoutApplyingUpdate();
        assertNewOrderAbsent();
    }

    @ParameterizedTest
    @EnumSource(value = Operation.class, names = {"ADD", "MODIFY", "DELETE"})
    void shouldMarkOutOfSyncWhenIncrementalUpdateHasSequenceGap(Operation operation) {
        completeSnapshotSync();

        applyOperation(operation, INSTRUMENT_ID, SEQUENCE_NUMBER + 2);

        assertOutOfSyncWithoutApplyingUpdate();
        assertNewOrderAbsent();
    }

    @ParameterizedTest
    @CsvSource({
            "ADD, 100", "ADD, 99",
            "MODIFY, 100", "MODIFY, 99",
            "DELETE, 100", "DELETE, 99"
    })
    void shouldIgnoreRepeatedAndOlderIncrementalUpdates(Operation operation, long sequenceNumber) {
        completeSnapshotSync();

        applyOperation(operation, INSTRUMENT_ID, sequenceNumber);

        OrderBookContext context = contextsByInstrumentId.get(INSTRUMENT_ID);
        assertAll(
                () -> assertEquals(OrderBookState.LIVE, context.getState()),
                () -> assertEquals(SEQUENCE_NUMBER, context.getLastSequenceNumber()),
                this::assertSnapshotOrdersUnchanged,
                this::assertNewOrderAbsent
        );
    }

    @Test
    void shouldTrackSequenceAcrossUpdatesAndIgnoreReplayBeforeDetectingGap() {
        completeSnapshotSync();
        OrderBookContext context = contextsByInstrumentId.get(INSTRUMENT_ID);
        OrderBook orderBook = context.getOrderBook();

        orderBookManager.addOrder(
                INSTRUMENT_ID, SEQUENCE_NUMBER + 1, NEW_ORDER_ID, BID_PRICE, QUANTITY, Side.BID);
        assertAll(
                () -> assertEquals(SEQUENCE_NUMBER + 1, context.getLastSequenceNumber()),
                () -> assertEquals(3L, orderBook.getTotalOrderCount()),
                () -> assertEquals(QUANTITY, orderBook.getOrder(NEW_ORDER_ID).getQuantity()),
                () -> assertEquals(2 * QUANTITY, orderBook.getPriceLevel(BID_PRICE, Side.BID).getQuantity())
        );

        long newQuantity = QUANTITY + 10L;
        orderBookManager.modifyOrder(INSTRUMENT_ID, SEQUENCE_NUMBER + 2, NEW_ORDER_ID, newQuantity);
        assertAll(
                () -> assertEquals(SEQUENCE_NUMBER + 2, context.getLastSequenceNumber()),
                () -> assertEquals(newQuantity, orderBook.getOrder(NEW_ORDER_ID).getQuantity()),
                () -> assertEquals(QUANTITY + newQuantity,
                        orderBook.getPriceLevel(BID_PRICE, Side.BID).getQuantity())
        );

        orderBookManager.deleteOrder(INSTRUMENT_ID, SEQUENCE_NUMBER + 2, NEW_ORDER_ID);
        assertAll(
                () -> assertEquals(OrderBookState.LIVE, context.getState()),
                () -> assertEquals(SEQUENCE_NUMBER + 2, context.getLastSequenceNumber()),
                () -> assertEquals(3L, orderBook.getTotalOrderCount()),
                () -> assertEquals(newQuantity, orderBook.getOrder(NEW_ORDER_ID).getQuantity()),
                () -> assertEquals(QUANTITY + newQuantity,
                        orderBook.getPriceLevel(BID_PRICE, Side.BID).getQuantity())
        );

        orderBookManager.deleteOrder(INSTRUMENT_ID, SEQUENCE_NUMBER + 3, NEW_ORDER_ID);
        assertAll(
                () -> assertEquals(OrderBookState.LIVE, context.getState()),
                () -> assertEquals(SEQUENCE_NUMBER + 3, context.getLastSequenceNumber()),
                this::assertSnapshotOrdersUnchanged,
                this::assertNewOrderAbsent
        );

        orderBookManager.modifyOrder(INSTRUMENT_ID, SEQUENCE_NUMBER + 5, ORDER_ID, newQuantity);
        assertAll(
                () -> assertEquals(OrderBookState.OUT_OF_SYNC, context.getState()),
                () -> assertEquals(SEQUENCE_NUMBER + 3, context.getLastSequenceNumber()),
                this::assertSnapshotOrdersUnchanged
        );
    }

    @ParameterizedTest
    @EnumSource(Operation.class)
    void shouldIgnoreEventsAfterLosingSynchronization(Operation operation) {
        completeSnapshotSync();
        orderBookManager.modifyOrder(INSTRUMENT_ID, SEQUENCE_NUMBER + 2, ORDER_ID, QUANTITY + 10L);
        assertEquals(OrderBookState.OUT_OF_SYNC, contextsByInstrumentId.get(INSTRUMENT_ID).getState());

        applyOperation(operation, INSTRUMENT_ID, SEQUENCE_NUMBER + 1);

        assertOutOfSyncWithoutApplyingUpdate();
        assertNewOrderAbsent();
    }

    @ParameterizedTest
    @EnumSource(Operation.class)
    void shouldIgnoreEventsForEmptyState(Operation operation) {
        OrderBookContext context = OrderBookContext.builder()
                .orderBook(new OnHeapOrderBook(16, 16, 8))
                .state(OrderBookState.EMPTY)
                .lastSequenceNumber(SEQUENCE_NUMBER)
                .build();
        contextsByInstrumentId.put(INSTRUMENT_ID, context);

        applyOperation(operation, INSTRUMENT_ID, SEQUENCE_NUMBER + 1);

        assertAll(
                () -> assertSame(context, contextsByInstrumentId.get(INSTRUMENT_ID)),
                () -> assertEquals(OrderBookState.EMPTY, context.getState()),
                () -> assertEquals(SEQUENCE_NUMBER, context.getLastSequenceNumber()),
                () -> assertEquals(0L, context.getOrderBook().getTotalOrderCount()),
                () -> assertEquals(NULL_PRICE, context.getOrderBook().getBestBid()),
                () -> assertEquals(NULL_PRICE, context.getOrderBook().getBestAsk())
        );
    }

    @ParameterizedTest
    @EnumSource(Operation.class)
    void shouldIgnoreUnknownInstrumentWithoutAffectingExistingInstrument(Operation operation) {
        completeSnapshotSync();
        OrderBookContext context = contextsByInstrumentId.get(INSTRUMENT_ID);

        applyOperation(operation, INSTRUMENT_ID + 1, SEQUENCE_NUMBER + 1);

        assertAll(
                () -> assertEquals(1, contextsByInstrumentId.size()),
                () -> assertSame(context, contextsByInstrumentId.get(INSTRUMENT_ID)),
                () -> assertEquals(OrderBookState.LIVE, context.getState()),
                () -> assertEquals(SEQUENCE_NUMBER, context.getLastSequenceNumber()),
                this::assertSnapshotOrdersUnchanged
        );
    }

    @ParameterizedTest
    @EnumSource(value = Operation.class, names = {"ADD", "ADD_SNAPSHOT"})
    void shouldMarkOutOfSyncWhenAddingDuplicateOrder(Operation operation) {
        startSnapshotWithOrders();
        if (operation == Operation.ADD) {
            orderBookManager.endSnapshotSync(INSTRUMENT_ID, SEQUENCE_NUMBER);
        }

        assertEquals(OperationResult.DUPLICATE_ORDER,
                applyOperation(operation, INSTRUMENT_ID, SEQUENCE_NUMBER + 1, ORDER_ID));

        assertOutOfSyncWithoutApplyingUpdate();
    }

    @ParameterizedTest
    @EnumSource(value = Operation.class, names = {"MODIFY", "DELETE"})
    void shouldMarkOutOfSyncWhenUpdatingMissingOrder(Operation operation) {
        completeSnapshotSync();

        assertEquals(OperationResult.UNKNOWN_ORDER,
                applyOperation(operation, INSTRUMENT_ID, SEQUENCE_NUMBER + 1, NEW_ORDER_ID));

        assertOutOfSyncWithoutApplyingUpdate();
        assertNewOrderAbsent();
    }

    @ParameterizedTest
    @CsvSource({"ADD, 0", "ADD, -1", "MODIFY, 0", "MODIFY, -1", "ADD_SNAPSHOT, 0", "ADD_SNAPSHOT, -1"})
    void shouldRejectInvalidQuantityAndMarkOutOfSync(Operation operation, long quantity) {
        startSnapshotWithOrders();
        if (operation != Operation.ADD_SNAPSHOT) {
            orderBookManager.endSnapshotSync(INSTRUMENT_ID, SEQUENCE_NUMBER);
        }

        OperationResult result = switch (operation) {
            case ADD -> orderBookManager.addOrder(INSTRUMENT_ID, SEQUENCE_NUMBER + 1,
                    NEW_ORDER_ID, BID_PRICE, quantity, Side.BID);
            case MODIFY -> orderBookManager.modifyOrder(
                    INSTRUMENT_ID, SEQUENCE_NUMBER + 1, ORDER_ID, quantity);
            case ADD_SNAPSHOT -> orderBookManager.addSnapshot(
                    INSTRUMENT_ID, NEW_ORDER_ID, BID_PRICE, quantity, Side.BID);
            default -> throw new AssertionError("Unexpected operation: " + operation);
        };

        assertEquals(OperationResult.INVALID_QUANTITY, result);

        assertOutOfSyncWithoutApplyingUpdate();
        assertNewOrderAbsent();
    }

    @ParameterizedTest
    @EnumSource(value = Operation.class, names = {"ADD", "ADD_SNAPSHOT"})
    void shouldRejectNullSideAndMarkOutOfSync(Operation operation) {
        startSnapshotWithOrders();
        if (operation == Operation.ADD) {
            orderBookManager.endSnapshotSync(INSTRUMENT_ID, SEQUENCE_NUMBER);
        }

        assertThrows(IllegalArgumentException.class, () -> {
            if (operation == Operation.ADD) {
                orderBookManager.addOrder(INSTRUMENT_ID, SEQUENCE_NUMBER + 1,
                        NEW_ORDER_ID, BID_PRICE, QUANTITY, null);
            } else {
                orderBookManager.addSnapshot(INSTRUMENT_ID, NEW_ORDER_ID, BID_PRICE, QUANTITY, null);
            }
        });

        assertOutOfSyncWithoutApplyingUpdate();
        assertNewOrderAbsent();
    }

    @Test
    void shouldCompleteEmptySnapshotAndAcceptFirstIncrementalOrder() {
        orderBookManager.startSnapshotSync(INSTRUMENT_ID, SEQUENCE_NUMBER, 0L);

        orderBookManager.endSnapshotSync(INSTRUMENT_ID, SEQUENCE_NUMBER);

        OrderBookContext context = contextsByInstrumentId.get(INSTRUMENT_ID);
        assertAll(
                () -> assertEquals(OrderBookState.LIVE, context.getState()),
                () -> assertEquals(SEQUENCE_NUMBER, context.getLastSequenceNumber()),
                () -> assertEquals(0L, context.getExpectedOrderCount()),
                () -> assertEquals(0L, context.getOrderBook().getTotalOrderCount())
        );

        orderBookManager.addOrder(INSTRUMENT_ID, SEQUENCE_NUMBER + 1, ORDER_ID, ASK_PRICE, QUANTITY, Side.ASK);
        assertAll(
                () -> assertEquals(OrderBookState.LIVE, context.getState()),
                () -> assertEquals(SEQUENCE_NUMBER + 1, context.getLastSequenceNumber()),
                () -> assertEquals(1L, context.getOrderBook().getTotalOrderCount()),
                () -> assertEquals(QUANTITY, context.getOrderBook().getOrder(ORDER_ID).getQuantity()),
                () -> assertEquals(ASK_PRICE, context.getOrderBook().getBestAsk())
        );
    }

    @Test
    void shouldRejectSnapshotWithMoreOrdersThanExpected() {
        startSnapshotWithOrders();
        orderBookManager.addSnapshot(INSTRUMENT_ID, NEW_ORDER_ID, BID_PRICE, QUANTITY, Side.BID);

        orderBookManager.endSnapshotSync(INSTRUMENT_ID, SEQUENCE_NUMBER);

        OrderBookContext context = contextsByInstrumentId.get(INSTRUMENT_ID);
        assertAll(
                () -> assertEquals(OrderBookState.OUT_OF_SYNC, context.getState()),
                () -> assertEquals(SEQUENCE_NUMBER, context.getLastSequenceNumber()),
                () -> assertEquals(EXPECTED_ORDER_COUNT, context.getExpectedOrderCount()),
                () -> assertEquals(3L, context.getOrderBook().getTotalOrderCount()),
                () -> assertEquals(QUANTITY, context.getOrderBook().getOrder(NEW_ORDER_ID).getQuantity()),
                () -> assertEquals(QUANTITY, context.getOrderBook().getOrder(ORDER_ID).getQuantity()),
                () -> assertEquals(QUANTITY, context.getOrderBook().getOrder(SECOND_ORDER_ID).getQuantity()),
                () -> assertEquals(2 * QUANTITY,
                        context.getOrderBook().getPriceLevel(BID_PRICE, Side.BID).getQuantity())
        );
    }

    @ParameterizedTest
    @ValueSource(longs = {SEQUENCE_NUMBER - 1, SEQUENCE_NUMBER + 1})
    void shouldMarkOutOfSyncWhenSnapshotEndSequenceDoesNotMatchStart(long endSequenceNumber) {
        startSnapshotWithOrders();

        orderBookManager.endSnapshotSync(INSTRUMENT_ID, endSequenceNumber);

        assertOutOfSyncWithoutApplyingUpdate();
    }

    @ParameterizedTest
    @EnumSource(value = Operation.class, names = {"ADD_SNAPSHOT", "END_SNAPSHOT"})
    void shouldMarkLiveContextOutOfSyncOnUnexpectedSnapshotEvent(Operation operation) {
        completeSnapshotSync();

        applyOperation(operation, INSTRUMENT_ID, SEQUENCE_NUMBER);

        assertOutOfSyncWithoutApplyingUpdate();
        assertNewOrderAbsent();
    }

    @ParameterizedTest
    @EnumSource(OrderBookState.class)
    void shouldStartFreshSnapshotFromAnyStateAndResumeUpdates(OrderBookState initialState) {
        startSnapshotWithOrders();
        if (initialState == OrderBookState.LIVE || initialState == OrderBookState.OUT_OF_SYNC) {
            orderBookManager.endSnapshotSync(INSTRUMENT_ID, SEQUENCE_NUMBER);
        }
        if (initialState == OrderBookState.OUT_OF_SYNC) {
            orderBookManager.modifyOrder(INSTRUMENT_ID, SEQUENCE_NUMBER + 2, ORDER_ID, QUANTITY + 10L);
        } else if (initialState == OrderBookState.EMPTY) {
            contextsByInstrumentId.get(INSTRUMENT_ID).setState(OrderBookState.EMPTY);
        }
        OrderBookContext previousContext = contextsByInstrumentId.get(INSTRUMENT_ID);
        assertEquals(initialState, previousContext.getState());
        long newSnapshotSequence = SEQUENCE_NUMBER - 50L;

        orderBookManager.startSnapshotSync(INSTRUMENT_ID, newSnapshotSequence, 1L);

        OrderBookContext context = contextsByInstrumentId.get(INSTRUMENT_ID);
        assertAll(
                () -> assertEquals(1, contextsByInstrumentId.size()),
                () -> assertNotSame(previousContext, context),
                () -> assertNotSame(previousContext.getOrderBook(), context.getOrderBook()),
                () -> assertEquals(OrderBookState.SYNC_IN_PROGRESS, context.getState()),
                () -> assertEquals(newSnapshotSequence, context.getLastSequenceNumber()),
                () -> assertEquals(1L, context.getExpectedOrderCount()),
                () -> assertEquals(0L, context.getOrderBook().getTotalOrderCount()),
                () -> assertEquals(NULL_PRICE, context.getOrderBook().getBestBid()),
                () -> assertEquals(NULL_PRICE, context.getOrderBook().getBestAsk())
        );

        orderBookManager.addSnapshot(INSTRUMENT_ID, NEW_ORDER_ID, ASK_PRICE, QUANTITY, Side.ASK);
        orderBookManager.endSnapshotSync(INSTRUMENT_ID, newSnapshotSequence);
        assertEquals(OrderBookState.LIVE, context.getState());

        orderBookManager.addOrder(INSTRUMENT_ID, newSnapshotSequence + 1,
                ORDER_ID, BID_PRICE, QUANTITY + 10L, Side.BID);
        assertAll(
                () -> assertEquals(OrderBookState.LIVE, context.getState()),
                () -> assertEquals(newSnapshotSequence + 1, context.getLastSequenceNumber()),
                () -> assertEquals(2L, context.getOrderBook().getTotalOrderCount()),
                () -> assertEquals(QUANTITY + 10L, context.getOrderBook().getOrder(ORDER_ID).getQuantity()),
                () -> assertEquals(QUANTITY, context.getOrderBook().getOrder(NEW_ORDER_ID).getQuantity()),
                () -> assertThrows(NoSuchElementException.class,
                        () -> context.getOrderBook().getOrder(SECOND_ORDER_ID)),
                () -> assertEquals(2L, previousContext.getOrderBook().getTotalOrderCount()),
                () -> assertEquals(QUANTITY, previousContext.getOrderBook().getOrder(ORDER_ID).getQuantity())
        );
    }

    @Test
    void shouldPreserveExistingContextWhenRestartHasNegativeOrderCount() {
        completeSnapshotSync();
        OrderBookContext context = contextsByInstrumentId.get(INSTRUMENT_ID);

        assertThrows(IllegalArgumentException.class,
                () -> orderBookManager.startSnapshotSync(INSTRUMENT_ID, SEQUENCE_NUMBER + 10, -1L));

        assertAll(
                () -> assertSame(context, contextsByInstrumentId.get(INSTRUMENT_ID)),
                () -> assertEquals(OrderBookState.LIVE, context.getState()),
                () -> assertEquals(SEQUENCE_NUMBER, context.getLastSequenceNumber()),
                this::assertSnapshotOrdersUnchanged
        );
    }

    @Test
    void shouldIsolateOrdersSequencesFailuresAndResynchronizationBetweenInstruments() {
        completeSnapshotSync();
        long otherInstrumentId = INSTRUMENT_ID + 1;
        long otherSequenceNumber = 500L;
        orderBookManager.startSnapshotSync(otherInstrumentId, otherSequenceNumber, 1L);
        orderBookManager.addSnapshot(otherInstrumentId, ORDER_ID, ASK_PRICE, QUANTITY + 10L, Side.ASK);
        orderBookManager.endSnapshotSync(otherInstrumentId, otherSequenceNumber);
        OrderBookContext context = contextsByInstrumentId.get(INSTRUMENT_ID);
        OrderBookContext otherContext = contextsByInstrumentId.get(otherInstrumentId);
        assertNotSame(context.getOrderBook(), otherContext.getOrderBook());

        orderBookManager.modifyOrder(INSTRUMENT_ID, SEQUENCE_NUMBER + 1, ORDER_ID, QUANTITY + 20L);
        assertAll(
                () -> assertEquals(OrderBookState.LIVE, otherContext.getState()),
                () -> assertEquals(otherSequenceNumber, otherContext.getLastSequenceNumber()),
                () -> assertEquals(QUANTITY + 10L, otherContext.getOrderBook().getOrder(ORDER_ID).getQuantity())
        );

        orderBookManager.modifyOrder(otherInstrumentId, otherSequenceNumber + 1, ORDER_ID, QUANTITY + 30L);
        assertAll(
                () -> assertEquals(OrderBookState.LIVE, context.getState()),
                () -> assertEquals(SEQUENCE_NUMBER + 1, context.getLastSequenceNumber()),
                () -> assertEquals(QUANTITY + 20L, context.getOrderBook().getOrder(ORDER_ID).getQuantity())
        );

        orderBookManager.deleteOrder(INSTRUMENT_ID, SEQUENCE_NUMBER + 3, ORDER_ID);
        assertEquals(OrderBookState.OUT_OF_SYNC, context.getState());
        assertOtherInstrumentUnchanged(otherContext, otherSequenceNumber + 1);

        orderBookManager.startSnapshotSync(INSTRUMENT_ID, SEQUENCE_NUMBER + 10, 0L);
        assertOtherInstrumentUnchanged(otherContext, otherSequenceNumber + 1);
        orderBookManager.endSnapshotSync(INSTRUMENT_ID, SEQUENCE_NUMBER + 10);
        assertAll(
                () -> assertEquals(2, contextsByInstrumentId.size()),
                () -> assertEquals(OrderBookState.LIVE, contextsByInstrumentId.get(INSTRUMENT_ID).getState()),
                () -> assertEquals(0L, contextsByInstrumentId.get(INSTRUMENT_ID).getOrderBook().getTotalOrderCount())
        );
        assertOtherInstrumentUnchanged(otherContext, otherSequenceNumber + 1);
    }

    private void assertOtherInstrumentUnchanged(OrderBookContext context, long sequenceNumber) {
        assertAll(
                () -> assertSame(context, contextsByInstrumentId.get(INSTRUMENT_ID + 1)),
                () -> assertEquals(OrderBookState.LIVE, context.getState()),
                () -> assertEquals(sequenceNumber, context.getLastSequenceNumber()),
                () -> assertEquals(1L, context.getExpectedOrderCount()),
                () -> assertEquals(1L, context.getOrderBook().getTotalOrderCount()),
                () -> assertEquals(QUANTITY + 30L, context.getOrderBook().getOrder(ORDER_ID).getQuantity()),
                () -> assertEquals(ASK_PRICE, context.getOrderBook().getOrder(ORDER_ID).getPrice()),
                () -> assertEquals(Side.ASK, context.getOrderBook().getOrder(ORDER_ID).getSide()),
                () -> assertEquals(QUANTITY + 30L,
                        context.getOrderBook().getPriceLevel(ASK_PRICE, Side.ASK).getQuantity()),
                () -> assertEquals(ASK_PRICE, context.getOrderBook().getBestAsk()),
                () -> assertEquals(NULL_PRICE, context.getOrderBook().getBestBid())
        );
    }

    private void assertNewOrderAbsent() {
        assertThrows(NoSuchElementException.class,
                () -> contextsByInstrumentId.get(INSTRUMENT_ID).getOrderBook().getOrder(NEW_ORDER_ID));
    }

    private void applyOperation(Operation operation, long instrumentId, long sequenceNumber) {
        long orderId = switch (operation) {
            case ADD, ADD_SNAPSHOT -> NEW_ORDER_ID;
            default -> ORDER_ID;
        };
        applyOperation(operation, instrumentId, sequenceNumber, orderId);
    }

    private OperationResult applyOperation(Operation operation, long instrumentId, long sequenceNumber, long orderId) {
        return switch (operation) {
            case ADD -> orderBookManager.addOrder(
                    instrumentId, sequenceNumber, orderId, BID_PRICE + 10L, QUANTITY, Side.BID);
            case MODIFY -> orderBookManager.modifyOrder(instrumentId, sequenceNumber, orderId, QUANTITY + 10L);
            case DELETE -> orderBookManager.deleteOrder(instrumentId, sequenceNumber, orderId);
            case ADD_SNAPSHOT -> orderBookManager.addSnapshot(
                    instrumentId, orderId, BID_PRICE + 10L, QUANTITY, Side.BID);
            case END_SNAPSHOT -> {
                orderBookManager.endSnapshotSync(instrumentId, sequenceNumber);
                yield null;
            }
        };
    }

    private enum Operation {
        ADD,
        MODIFY,
        DELETE,
        ADD_SNAPSHOT,
        END_SNAPSHOT
    }

    private void startSnapshotWithOrders() {
        orderBookManager.startSnapshotSync(
                INSTRUMENT_ID, SEQUENCE_NUMBER, EXPECTED_ORDER_COUNT);
        orderBookManager.addSnapshot(INSTRUMENT_ID, ORDER_ID, BID_PRICE, QUANTITY, Side.BID);
        orderBookManager.addSnapshot(INSTRUMENT_ID, SECOND_ORDER_ID, ASK_PRICE, QUANTITY, Side.ASK);
    }

    private void completeSnapshotSync() {
        startSnapshotWithOrders();
        orderBookManager.endSnapshotSync(INSTRUMENT_ID, SEQUENCE_NUMBER);
        assertEquals(OrderBookState.LIVE, contextsByInstrumentId.get(INSTRUMENT_ID).getState());
    }

    private void assertOutOfSyncWithoutApplyingUpdate() {
        OrderBookContext context = contextsByInstrumentId.get(INSTRUMENT_ID);
        assertAll(
                () -> assertEquals(OrderBookState.OUT_OF_SYNC, context.getState()),
                () -> assertEquals(SEQUENCE_NUMBER, context.getLastSequenceNumber()),
                () -> assertEquals(EXPECTED_ORDER_COUNT, context.getExpectedOrderCount()),
                this::assertSnapshotOrdersUnchanged
        );
    }

    private void assertSnapshotOrdersUnchanged() {
        OrderBook orderBook = contextsByInstrumentId.get(INSTRUMENT_ID).getOrderBook();
        assertAll(
                () -> assertEquals(EXPECTED_ORDER_COUNT, orderBook.getTotalOrderCount()),
                () -> assertEquals(ORDER_ID, orderBook.getOrder(ORDER_ID).getOrderId()),
                () -> assertEquals(BID_PRICE, orderBook.getOrder(ORDER_ID).getPrice()),
                () -> assertEquals(QUANTITY, orderBook.getOrder(ORDER_ID).getQuantity()),
                () -> assertEquals(Side.BID, orderBook.getOrder(ORDER_ID).getSide()),
                () -> assertEquals(SECOND_ORDER_ID, orderBook.getOrder(SECOND_ORDER_ID).getOrderId()),
                () -> assertEquals(ASK_PRICE, orderBook.getOrder(SECOND_ORDER_ID).getPrice()),
                () -> assertEquals(QUANTITY, orderBook.getOrder(SECOND_ORDER_ID).getQuantity()),
                () -> assertEquals(Side.ASK, orderBook.getOrder(SECOND_ORDER_ID).getSide()),
                () -> assertEquals(QUANTITY, orderBook.getPriceLevel(BID_PRICE, Side.BID).getQuantity()),
                () -> assertEquals(QUANTITY, orderBook.getPriceLevel(ASK_PRICE, Side.ASK).getQuantity()),
                () -> assertEquals(BID_PRICE, orderBook.getBestBid()),
                () -> assertEquals(ASK_PRICE, orderBook.getBestAsk())
        );
    }
}
