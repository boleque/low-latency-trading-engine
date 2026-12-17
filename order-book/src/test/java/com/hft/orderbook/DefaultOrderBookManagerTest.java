package com.hft.orderbook;

import org.agrona.collections.Long2ObjectHashMap;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.EnumSource;
import org.junit.jupiter.params.provider.ValueSource;

import static com.hft.orderbook.OrderBook.NULL_PRICE;
import static org.junit.jupiter.api.Assertions.assertAll;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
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
                () -> assertTrue(orderBook.containsOrder(ORDER_ID)),
                () -> assertEquals(BID_PRICE, orderBook.getOrderPrice(ORDER_ID)),
                () -> assertEquals(QUANTITY, orderBook.getOrderQuantity(ORDER_ID)),
                () -> assertEquals(Side.BID, orderBook.getOrderSide(ORDER_ID)),
                () -> assertEquals(QUANTITY, levelQuantity(orderBook, Side.BID, BID_PRICE)),
                () -> assertEquals(BID_PRICE, orderBook.getBestBid()),
                () -> assertEquals(NULL_PRICE, orderBook.getBestAsk())
        );
    }

    @Test
    void shouldSuccessfullyEndSnapshotSync() {
        startSnapshotWithOrders();

        OperationResult result = orderBookManager.endSnapshotSync(INSTRUMENT_ID, SEQUENCE_NUMBER);

        OrderBookContext context = contextsByInstrumentId.get(INSTRUMENT_ID);
        assertAll(
                () -> assertEquals(OperationResult.APPLIED, result),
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
                () -> assertTrue(orderBook.containsOrder(NEW_ORDER_ID)),
                () -> assertEquals(newPrice, orderBook.getOrderPrice(NEW_ORDER_ID)),
                () -> assertEquals(QUANTITY, orderBook.getOrderQuantity(NEW_ORDER_ID)),
                () -> assertEquals(Side.BID, orderBook.getOrderSide(NEW_ORDER_ID)),
                () -> assertEquals(QUANTITY, levelQuantity(orderBook, Side.BID, newPrice)),
                () -> assertEquals(newPrice, orderBook.getBestBid()),
                () -> assertEquals(ASK_PRICE, orderBook.getBestAsk()),
                () -> assertEquals(QUANTITY, orderBook.getOrderQuantity(ORDER_ID)),
                () -> assertEquals(QUANTITY, orderBook.getOrderQuantity(SECOND_ORDER_ID))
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
                () -> assertEquals(newQuantity, orderBook.getOrderQuantity(ORDER_ID)),
                () -> assertEquals(newQuantity, levelQuantity(orderBook, Side.BID, BID_PRICE)),
                () -> assertEquals(QUANTITY, orderBook.getOrderQuantity(SECOND_ORDER_ID)),
                () -> assertEquals(QUANTITY, levelQuantity(orderBook, Side.ASK, ASK_PRICE)),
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
                () -> assertFalse(orderBook.containsOrder(ORDER_ID)),
                () -> assertEquals(-1, levelIndex(orderBook, Side.BID, BID_PRICE)),
                () -> assertEquals(QUANTITY, orderBook.getOrderQuantity(SECOND_ORDER_ID)),
                () -> assertEquals(QUANTITY, levelQuantity(orderBook, Side.ASK, ASK_PRICE)),
                () -> assertEquals(NULL_PRICE, orderBook.getBestBid()),
                () -> assertEquals(ASK_PRICE, orderBook.getBestAsk())
        );
    }

    @ParameterizedTest
    @EnumSource(OrderBookState.class)
    void shouldBeLiveOnlyInLiveState(OrderBookState state) {
        completeSnapshotSync();
        contextsByInstrumentId.get(INSTRUMENT_ID).setState(state);

        assertAll(
                () -> assertEquals(state == OrderBookState.LIVE, orderBookManager.isLive(INSTRUMENT_ID)),
                () -> assertFalse(orderBookManager.isLive(INSTRUMENT_ID + 1))
        );
    }

    @Test
    void shouldReturnLevelQuantityOfInstrumentBook() {
        completeSnapshotSync();

        assertAll(
                () -> assertEquals(QUANTITY, orderBookManager.getLevelQuantity(INSTRUMENT_ID, Side.BID, 0)),
                () -> assertEquals(QUANTITY, orderBookManager.getLevelQuantity(INSTRUMENT_ID, Side.ASK, 0)),
                () -> assertEquals(0L, orderBookManager.getLevelQuantity(INSTRUMENT_ID, Side.BID, 1)),
                () -> assertEquals(0L, orderBookManager.getLevelQuantity(INSTRUMENT_ID + 1, Side.BID, 0))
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

        OperationResult result = orderBookManager.endSnapshotSync(INSTRUMENT_ID, SEQUENCE_NUMBER);

        OrderBookContext context = contextsByInstrumentId.get(INSTRUMENT_ID);
        assertAll(
                () -> assertEquals(OperationResult.ORDER_COUNT_MISMATCH, result),
                () -> assertEquals(OrderBookState.OUT_OF_SYNC, context.getState()),
                () -> assertEquals(SEQUENCE_NUMBER, context.getLastSequenceNumber()),
                () -> assertEquals(EXPECTED_ORDER_COUNT, context.getExpectedOrderCount()),
                () -> assertEquals(1L, context.getOrderBook().getTotalOrderCount()),
                () -> assertEquals(QUANTITY, context.getOrderBook().getOrderQuantity(ORDER_ID)),
                () -> assertEquals(BID_PRICE, context.getOrderBook().getBestBid())
        );
    }

    @ParameterizedTest
    @EnumSource(value = Operation.class, names = {"ADD", "MODIFY", "DELETE"})
    void shouldMarkOutOfSyncWhenIncrementalUpdateArrivesDuringSnapshotSync(Operation operation) {
        startSnapshotWithOrders();

        assertEquals(OperationResult.INVALID_STATE, applyOperation(operation, INSTRUMENT_ID, SEQUENCE_NUMBER + 1));

        assertOutOfSyncWithoutApplyingUpdate();
        assertNewOrderAbsent();
    }

    @ParameterizedTest
    @EnumSource(value = Operation.class, names = {"ADD", "MODIFY", "DELETE"})
    void shouldMarkOutOfSyncWhenIncrementalUpdateHasSequenceGap(Operation operation) {
        completeSnapshotSync();

        assertEquals(OperationResult.SEQUENCE_MISMATCH,
                applyOperation(operation, INSTRUMENT_ID, SEQUENCE_NUMBER + 2));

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

        OperationResult result = applyOperation(operation, INSTRUMENT_ID, sequenceNumber);

        OrderBookContext context = contextsByInstrumentId.get(INSTRUMENT_ID);
        assertAll(
                () -> assertEquals(OperationResult.IGNORED, result),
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
                () -> assertEquals(QUANTITY, orderBook.getOrderQuantity(NEW_ORDER_ID)),
                () -> assertEquals(2 * QUANTITY, levelQuantity(orderBook, Side.BID, BID_PRICE))
        );

        long newQuantity = QUANTITY + 10L;
        orderBookManager.modifyOrder(INSTRUMENT_ID, SEQUENCE_NUMBER + 2, NEW_ORDER_ID, newQuantity);
        assertAll(
                () -> assertEquals(SEQUENCE_NUMBER + 2, context.getLastSequenceNumber()),
                () -> assertEquals(newQuantity, orderBook.getOrderQuantity(NEW_ORDER_ID)),
                () -> assertEquals(QUANTITY + newQuantity,
                        levelQuantity(orderBook, Side.BID, BID_PRICE))
        );

        orderBookManager.deleteOrder(INSTRUMENT_ID, SEQUENCE_NUMBER + 2, NEW_ORDER_ID);
        assertAll(
                () -> assertEquals(OrderBookState.LIVE, context.getState()),
                () -> assertEquals(SEQUENCE_NUMBER + 2, context.getLastSequenceNumber()),
                () -> assertEquals(3L, orderBook.getTotalOrderCount()),
                () -> assertEquals(newQuantity, orderBook.getOrderQuantity(NEW_ORDER_ID)),
                () -> assertEquals(QUANTITY + newQuantity,
                        levelQuantity(orderBook, Side.BID, BID_PRICE))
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

        assertEquals(OperationResult.IGNORED, applyOperation(operation, INSTRUMENT_ID, SEQUENCE_NUMBER + 1));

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

        OperationResult result = applyOperation(operation, INSTRUMENT_ID, SEQUENCE_NUMBER + 1);

        assertAll(
                () -> assertEquals(OperationResult.IGNORED, result),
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

        OperationResult result = applyOperation(operation, INSTRUMENT_ID + 1, SEQUENCE_NUMBER + 1);

        assertAll(
                () -> assertEquals(OperationResult.IGNORED, result),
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
                () -> assertEquals(QUANTITY, context.getOrderBook().getOrderQuantity(ORDER_ID)),
                () -> assertEquals(ASK_PRICE, context.getOrderBook().getBestAsk())
        );
    }

    @Test
    void shouldRejectSnapshotWithMoreOrdersThanExpected() {
        startSnapshotWithOrders();
        orderBookManager.addSnapshot(INSTRUMENT_ID, NEW_ORDER_ID, BID_PRICE, QUANTITY, Side.BID);

        OperationResult result = orderBookManager.endSnapshotSync(INSTRUMENT_ID, SEQUENCE_NUMBER);

        OrderBookContext context = contextsByInstrumentId.get(INSTRUMENT_ID);
        assertAll(
                () -> assertEquals(OperationResult.ORDER_COUNT_MISMATCH, result),
                () -> assertEquals(OrderBookState.OUT_OF_SYNC, context.getState()),
                () -> assertEquals(SEQUENCE_NUMBER, context.getLastSequenceNumber()),
                () -> assertEquals(EXPECTED_ORDER_COUNT, context.getExpectedOrderCount()),
                () -> assertEquals(3L, context.getOrderBook().getTotalOrderCount()),
                () -> assertEquals(QUANTITY, context.getOrderBook().getOrderQuantity(NEW_ORDER_ID)),
                () -> assertEquals(QUANTITY, context.getOrderBook().getOrderQuantity(ORDER_ID)),
                () -> assertEquals(QUANTITY, context.getOrderBook().getOrderQuantity(SECOND_ORDER_ID)),
                () -> assertEquals(2 * QUANTITY,
                        levelQuantity(context.getOrderBook(), Side.BID, BID_PRICE))
        );
    }

    @ParameterizedTest
    @ValueSource(longs = {SEQUENCE_NUMBER - 1, SEQUENCE_NUMBER + 1})
    void shouldMarkOutOfSyncWhenSnapshotEndSequenceDoesNotMatchStart(long endSequenceNumber) {
        startSnapshotWithOrders();

        assertEquals(OperationResult.SEQUENCE_MISMATCH,
                orderBookManager.endSnapshotSync(INSTRUMENT_ID, endSequenceNumber));

        assertOutOfSyncWithoutApplyingUpdate();
    }

    @ParameterizedTest
    @EnumSource(value = Operation.class, names = {"ADD_SNAPSHOT", "END_SNAPSHOT"})
    void shouldMarkLiveContextOutOfSyncOnUnexpectedSnapshotEvent(Operation operation) {
        completeSnapshotSync();

        assertEquals(OperationResult.INVALID_STATE, applyOperation(operation, INSTRUMENT_ID, SEQUENCE_NUMBER));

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
                () -> assertEquals(QUANTITY + 10L, context.getOrderBook().getOrderQuantity(ORDER_ID)),
                () -> assertEquals(QUANTITY, context.getOrderBook().getOrderQuantity(NEW_ORDER_ID)),
                () -> assertFalse(context.getOrderBook().containsOrder(SECOND_ORDER_ID)),
                () -> assertEquals(2L, previousContext.getOrderBook().getTotalOrderCount()),
                () -> assertEquals(QUANTITY, previousContext.getOrderBook().getOrderQuantity(ORDER_ID))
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
                () -> assertEquals(QUANTITY + 10L, otherContext.getOrderBook().getOrderQuantity(ORDER_ID))
        );

        orderBookManager.modifyOrder(otherInstrumentId, otherSequenceNumber + 1, ORDER_ID, QUANTITY + 30L);
        assertAll(
                () -> assertEquals(OrderBookState.LIVE, context.getState()),
                () -> assertEquals(SEQUENCE_NUMBER + 1, context.getLastSequenceNumber()),
                () -> assertEquals(QUANTITY + 20L, context.getOrderBook().getOrderQuantity(ORDER_ID))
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
                () -> assertEquals(QUANTITY + 30L, context.getOrderBook().getOrderQuantity(ORDER_ID)),
                () -> assertEquals(ASK_PRICE, context.getOrderBook().getOrderPrice(ORDER_ID)),
                () -> assertEquals(Side.ASK, context.getOrderBook().getOrderSide(ORDER_ID)),
                () -> assertEquals(QUANTITY + 30L,
                        levelQuantity(context.getOrderBook(), Side.ASK, ASK_PRICE)),
                () -> assertEquals(ASK_PRICE, context.getOrderBook().getBestAsk()),
                () -> assertEquals(NULL_PRICE, context.getOrderBook().getBestBid())
        );
    }

    private void assertNewOrderAbsent() {
        assertFalse(contextsByInstrumentId.get(INSTRUMENT_ID).getOrderBook().containsOrder(NEW_ORDER_ID));
    }

    private OperationResult applyOperation(Operation operation, long instrumentId, long sequenceNumber) {
        long orderId = switch (operation) {
            case ADD, ADD_SNAPSHOT -> NEW_ORDER_ID;
            default -> ORDER_ID;
        };
        return applyOperation(operation, instrumentId, sequenceNumber, orderId);
    }

    private OperationResult applyOperation(Operation operation, long instrumentId, long sequenceNumber, long orderId) {
        return switch (operation) {
            case ADD -> orderBookManager.addOrder(
                    instrumentId, sequenceNumber, orderId, BID_PRICE + 10L, QUANTITY, Side.BID);
            case MODIFY -> orderBookManager.modifyOrder(instrumentId, sequenceNumber, orderId, QUANTITY + 10L);
            case DELETE -> orderBookManager.deleteOrder(instrumentId, sequenceNumber, orderId);
            case ADD_SNAPSHOT -> orderBookManager.addSnapshot(
                    instrumentId, orderId, BID_PRICE + 10L, QUANTITY, Side.BID);
            case END_SNAPSHOT -> orderBookManager.endSnapshotSync(instrumentId, sequenceNumber);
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
                () -> assertTrue(orderBook.containsOrder(ORDER_ID)),
                () -> assertEquals(BID_PRICE, orderBook.getOrderPrice(ORDER_ID)),
                () -> assertEquals(QUANTITY, orderBook.getOrderQuantity(ORDER_ID)),
                () -> assertEquals(Side.BID, orderBook.getOrderSide(ORDER_ID)),
                () -> assertTrue(orderBook.containsOrder(SECOND_ORDER_ID)),
                () -> assertEquals(ASK_PRICE, orderBook.getOrderPrice(SECOND_ORDER_ID)),
                () -> assertEquals(QUANTITY, orderBook.getOrderQuantity(SECOND_ORDER_ID)),
                () -> assertEquals(Side.ASK, orderBook.getOrderSide(SECOND_ORDER_ID)),
                () -> assertEquals(QUANTITY, levelQuantity(orderBook, Side.BID, BID_PRICE)),
                () -> assertEquals(QUANTITY, levelQuantity(orderBook, Side.ASK, ASK_PRICE)),
                () -> assertEquals(BID_PRICE, orderBook.getBestBid()),
                () -> assertEquals(ASK_PRICE, orderBook.getBestAsk())
        );
    }

    private static int levelIndex(OrderBook orderBook, Side side, long price) {
        for (int level = 0; level < orderBook.getDepth(side); level++) {
            if (orderBook.getLevelPrice(side, level) == price) {
                return level;
            }
        }
        return -1;
    }

    private static long levelQuantity(OrderBook orderBook, Side side, long price) {
        return orderBook.getLevelQuantity(side, levelIndex(orderBook, side, price));
    }
}
