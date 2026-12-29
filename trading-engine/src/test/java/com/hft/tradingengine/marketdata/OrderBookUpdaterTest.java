package com.hft.tradingengine.marketdata;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.NoSuchElementException;

import io.micrometer.core.instrument.simple.SimpleMeterRegistry;
import org.agrona.collections.Long2ObjectHashMap;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;

import com.hft.marketdata.sbe.Side;
import com.hft.tradingengine.metrics.EngineMetrics;
import com.hft.tradingengine.orderbook.OperationResult;
import com.hft.tradingengine.orderbook.OrderBookManager;
import com.hft.tradingengine.strategy.Strategy;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

public class OrderBookUpdaterTest {

    private static final long INSTRUMENT_ID = 7L;
    private static final long SEQUENCE_NUMBER = 100L;
    private static final long ORDER_ID = 42L;
    private static final long PRICE = 1_050L;
    private static final long QUANTITY = 25L;
    private static final long EXPECTED_ORDER_COUNT = 3L;

    private final RecordingOrderBookManager manager = new RecordingOrderBookManager();
    private final List<Throwable> errors = new ArrayList<>();
    private final List<Long> updatedInstruments = new ArrayList<>();
    private final Long2ObjectHashMap<Strategy[]> strategiesByInstrumentId = strategiesFor(INSTRUMENT_ID, updatedInstruments::add);
    private final EngineMetrics metrics = new EngineMetrics(new SimpleMeterRegistry(), new long[] {INSTRUMENT_ID});
    private final OrderBookUpdater updater = new OrderBookUpdater(manager, strategiesByInstrumentId, metrics, errors::add);

    @Test
    void shouldForwardOrderAddWithBidSide() {
        updater.onOrderAdd(INSTRUMENT_ID, SEQUENCE_NUMBER, ORDER_ID, Side.BID, PRICE, QUANTITY);

        assertEquals(List.of(List.of("addOrder", INSTRUMENT_ID, SEQUENCE_NUMBER, ORDER_ID, PRICE, QUANTITY,
                com.hft.tradingengine.orderbook.Side.BID)), manager.calls);
        assertTrue(errors.isEmpty());
    }

    @Test
    void shouldForwardOrderAddWithAskSide() {
        updater.onOrderAdd(INSTRUMENT_ID, SEQUENCE_NUMBER, ORDER_ID, Side.ASK, PRICE, QUANTITY);

        assertEquals(List.of(List.of("addOrder", INSTRUMENT_ID, SEQUENCE_NUMBER, ORDER_ID, PRICE, QUANTITY,
                com.hft.tradingengine.orderbook.Side.ASK)), manager.calls);
        assertTrue(errors.isEmpty());
    }

    @Test
    void shouldForwardOrderModify() {
        updater.onOrderModify(INSTRUMENT_ID, SEQUENCE_NUMBER, ORDER_ID, QUANTITY);

        assertEquals(List.of(List.of("modifyOrder", INSTRUMENT_ID, SEQUENCE_NUMBER, ORDER_ID, QUANTITY)),
                manager.calls);
        assertTrue(errors.isEmpty());
    }

    @Test
    void shouldForwardOrderDelete() {
        updater.onOrderDelete(INSTRUMENT_ID, SEQUENCE_NUMBER, ORDER_ID);

        assertEquals(List.of(List.of("deleteOrder", INSTRUMENT_ID, SEQUENCE_NUMBER, ORDER_ID)), manager.calls);
        assertTrue(errors.isEmpty());
    }

    @Test
    void shouldForwardSnapshotStart() {
        updater.onSnapshotStart(INSTRUMENT_ID, SEQUENCE_NUMBER, EXPECTED_ORDER_COUNT);

        assertEquals(List.of(List.of("startSnapshotSync", INSTRUMENT_ID, SEQUENCE_NUMBER, EXPECTED_ORDER_COUNT)),
                manager.calls);
        assertTrue(errors.isEmpty());
    }

    @Test
    void shouldForwardSnapshotOrder() {
        updater.onSnapshotOrder(INSTRUMENT_ID, ORDER_ID, Side.ASK, PRICE, QUANTITY);

        assertEquals(List.of(List.of("addSnapshot", INSTRUMENT_ID, ORDER_ID, PRICE, QUANTITY,
                com.hft.tradingengine.orderbook.Side.ASK)), manager.calls);
        assertTrue(errors.isEmpty());
    }

    @Test
    void shouldForwardSnapshotEnd() {
        updater.onSnapshotEnd(INSTRUMENT_ID, SEQUENCE_NUMBER);

        assertEquals(List.of(List.of("endSnapshotSync", INSTRUMENT_ID, SEQUENCE_NUMBER)), manager.calls);
        assertTrue(errors.isEmpty());
    }

    @Test
    void shouldReportManagerExceptionInsteadOfThrowing() {
        RuntimeException failure = new NoSuchElementException("missing order");
        manager.failure = failure;

        updater.onOrderAdd(INSTRUMENT_ID, SEQUENCE_NUMBER, ORDER_ID, Side.BID, PRICE, QUANTITY);
        updater.onOrderModify(INSTRUMENT_ID, SEQUENCE_NUMBER, ORDER_ID, QUANTITY);
        updater.onOrderDelete(INSTRUMENT_ID, SEQUENCE_NUMBER, ORDER_ID);
        updater.onSnapshotStart(INSTRUMENT_ID, SEQUENCE_NUMBER, EXPECTED_ORDER_COUNT);
        updater.onSnapshotOrder(INSTRUMENT_ID, ORDER_ID, Side.ASK, PRICE, QUANTITY);
        updater.onSnapshotEnd(INSTRUMENT_ID, SEQUENCE_NUMBER);

        assertEquals(6, errors.size());
        errors.forEach(error -> assertSame(failure, error));
        assertTrue(updatedInstruments.isEmpty());
    }

    @Test
    void shouldNotifyStrategyWhenUpdateIsApplied() {
        updater.onOrderAdd(INSTRUMENT_ID, SEQUENCE_NUMBER, ORDER_ID, Side.BID, PRICE, QUANTITY);
        updater.onOrderModify(INSTRUMENT_ID, SEQUENCE_NUMBER, ORDER_ID, QUANTITY);
        updater.onOrderDelete(INSTRUMENT_ID, SEQUENCE_NUMBER, ORDER_ID);
        updater.onSnapshotEnd(INSTRUMENT_ID, SEQUENCE_NUMBER);

        assertEquals(List.of(INSTRUMENT_ID, INSTRUMENT_ID, INSTRUMENT_ID, INSTRUMENT_ID), updatedInstruments);
    }

    @Test
    void shouldNotifyAllStrategiesOfInstrumentInOrder() {
        List<String> calls = new ArrayList<>();
        OrderBookUpdater updater = new OrderBookUpdater(
                manager,
                strategiesFor(INSTRUMENT_ID, id -> calls.add("first:" + id), id -> calls.add("second:" + id)),
                metrics,
                errors::add);

        updater.onOrderDelete(INSTRUMENT_ID, SEQUENCE_NUMBER, ORDER_ID);

        assertEquals(List.of("first:7", "second:7"), calls);
    }

    @Test
    void shouldNotNotifyStrategiesOfOtherInstruments() {
        updater.onOrderDelete(INSTRUMENT_ID + 1, SEQUENCE_NUMBER, ORDER_ID);

        assertTrue(updatedInstruments.isEmpty());
        assertTrue(errors.isEmpty());
    }

    @Test
    void shouldNotNotifyStrategyDuringSnapshotSync() {
        updater.onSnapshotStart(INSTRUMENT_ID, SEQUENCE_NUMBER, EXPECTED_ORDER_COUNT);
        updater.onSnapshotOrder(INSTRUMENT_ID, ORDER_ID, Side.ASK, PRICE, QUANTITY);

        assertTrue(updatedInstruments.isEmpty());
    }

    @ParameterizedTest
    @EnumSource(value = OperationResult.class, names = "APPLIED", mode = EnumSource.Mode.EXCLUDE)
    void shouldNotNotifyStrategyWhenUpdateIsNotApplied(OperationResult result) {
        manager.result = result;

        updater.onOrderAdd(INSTRUMENT_ID, SEQUENCE_NUMBER, ORDER_ID, Side.BID, PRICE, QUANTITY);
        updater.onOrderModify(INSTRUMENT_ID, SEQUENCE_NUMBER, ORDER_ID, QUANTITY);
        updater.onOrderDelete(INSTRUMENT_ID, SEQUENCE_NUMBER, ORDER_ID);
        updater.onSnapshotEnd(INSTRUMENT_ID, SEQUENCE_NUMBER);

        assertTrue(updatedInstruments.isEmpty());
    }

    @Test
    void shouldReportRejectedOperation() {
        manager.result = OperationResult.UNKNOWN_ORDER;

        updater.onOrderAdd(INSTRUMENT_ID, SEQUENCE_NUMBER, ORDER_ID, Side.BID, PRICE, QUANTITY);
        updater.onOrderModify(INSTRUMENT_ID, SEQUENCE_NUMBER, ORDER_ID, QUANTITY);
        updater.onOrderDelete(INSTRUMENT_ID, SEQUENCE_NUMBER, ORDER_ID);
        updater.onSnapshotOrder(INSTRUMENT_ID, ORDER_ID, Side.ASK, PRICE, QUANTITY);

        assertEquals(4, errors.size());
        errors.forEach(error -> assertEquals(
                "Order book operation rejected: UNKNOWN_ORDER, instrumentId=7, orderId=42", error.getMessage()));
    }

    @Test
    void shouldReportRejectedSnapshotEnd() {
        manager.result = OperationResult.SEQUENCE_MISMATCH;

        updater.onSnapshotEnd(INSTRUMENT_ID, SEQUENCE_NUMBER);

        assertEquals(1, errors.size());
        assertEquals("Order book operation rejected: SEQUENCE_MISMATCH, instrumentId=7, sequenceNumber=100",
                errors.get(0).getMessage());
    }

    @Test
    void shouldReportRejectedSnapshotStart() {
        manager.result = OperationResult.INVALID_ORDER_COUNT;

        updater.onSnapshotStart(INSTRUMENT_ID, SEQUENCE_NUMBER, -1L);

        assertEquals(1, errors.size());
        assertEquals("Order book operation rejected: INVALID_ORDER_COUNT, instrumentId=7, sequenceNumber=100",
                errors.get(0).getMessage());
    }

    @Test
    void shouldNotReportIgnoredOperation() {
        manager.result = OperationResult.IGNORED;

        updater.onOrderAdd(INSTRUMENT_ID, SEQUENCE_NUMBER, ORDER_ID, Side.BID, PRICE, QUANTITY);
        updater.onOrderModify(INSTRUMENT_ID, SEQUENCE_NUMBER, ORDER_ID, QUANTITY);
        updater.onOrderDelete(INSTRUMENT_ID, SEQUENCE_NUMBER, ORDER_ID);
        updater.onSnapshotOrder(INSTRUMENT_ID, ORDER_ID, Side.ASK, PRICE, QUANTITY);
        updater.onSnapshotEnd(INSTRUMENT_ID, SEQUENCE_NUMBER);

        assertEquals(5, manager.calls.size());
        assertTrue(errors.isEmpty());
    }

    @Test
    void shouldForwardNullSideToManager() {
        updater.onOrderAdd(INSTRUMENT_ID, SEQUENCE_NUMBER, ORDER_ID, Side.NULL_VAL, PRICE, QUANTITY);
        updater.onSnapshotOrder(INSTRUMENT_ID, ORDER_ID, Side.NULL_VAL, PRICE, QUANTITY);

        assertEquals(List.of(
                Arrays.asList("addOrder", INSTRUMENT_ID, SEQUENCE_NUMBER, ORDER_ID, PRICE, QUANTITY, null),
                Arrays.asList("addSnapshot", INSTRUMENT_ID, ORDER_ID, PRICE, QUANTITY, null)), manager.calls);
    }

    @Test
    void shouldReportUnknownMessage() {
        updater.onUnknown(2, 99);

        assertTrue(manager.calls.isEmpty());
        assertEquals(1, errors.size());
        assertEquals("Unknown market data message: schemaId=2, templateId=99", errors.get(0).getMessage());
    }

    @Test
    void shouldReportMalformedMessage() {
        updater.onMalformed(1, 5);

        assertTrue(manager.calls.isEmpty());
        assertEquals(1, errors.size());
        assertEquals("Malformed market data message: templateId=1, length=5", errors.get(0).getMessage());
    }

    @Test
    void shouldRejectNullArguments() {
        assertThrows(NullPointerException.class, () -> new OrderBookUpdater(null, strategiesByInstrumentId, metrics, errors::add));
        assertThrows(NullPointerException.class, () -> new OrderBookUpdater(manager, null, metrics, errors::add));
        assertThrows(NullPointerException.class, () -> new OrderBookUpdater(manager, strategiesByInstrumentId, null, errors::add));
        assertThrows(NullPointerException.class, () -> new OrderBookUpdater(manager, strategiesByInstrumentId, metrics, null));
    }

    private static Long2ObjectHashMap<Strategy[]> strategiesFor(long instrumentId, Strategy... strategies) {
        Long2ObjectHashMap<Strategy[]> strategiesByInstrumentId = new Long2ObjectHashMap<>();
        strategiesByInstrumentId.put(instrumentId, strategies);
        return strategiesByInstrumentId;
    }

    private static final class RecordingOrderBookManager implements OrderBookManager {

        private final List<List<Object>> calls = new ArrayList<>();
        private RuntimeException failure;
        private OperationResult result = OperationResult.APPLIED;

        @Override
        public boolean isLive(long instrumentId) {
            return false;
        }

        @Override
        public long getLevelPrice(long instrumentId, com.hft.tradingengine.orderbook.Side side, int level) {
            return 0;
        }

        @Override
        public long getLevelQuantity(long instrumentId, com.hft.tradingengine.orderbook.Side side, int level) {
            return 0;
        }

        @Override
        public OperationResult startSnapshotSync(long instrumentId, long sequenceNumber, long expectedOrderCount) {
            record(List.of("startSnapshotSync", instrumentId, sequenceNumber, expectedOrderCount));
            return result;
        }

        @Override
        public OperationResult addSnapshot(
                long instrumentId, long orderId, long price, long quantity,
                com.hft.tradingengine.orderbook.Side side) {
            record(Arrays.asList("addSnapshot", instrumentId, orderId, price, quantity, side));
            return result;
        }

        @Override
        public OperationResult endSnapshotSync(long instrumentId, long sequenceNumber) {
            record(List.of("endSnapshotSync", instrumentId, sequenceNumber));
            return result;
        }

        @Override
        public OperationResult addOrder(
                long instrumentId, long sequenceNumber, long orderId, long price, long quantity,
                com.hft.tradingengine.orderbook.Side side) {
            record(Arrays.asList("addOrder", instrumentId, sequenceNumber, orderId, price, quantity, side));
            return result;
        }

        @Override
        public OperationResult modifyOrder(long instrumentId, long sequenceNumber, long orderId, long newQuantity) {
            record(List.of("modifyOrder", instrumentId, sequenceNumber, orderId, newQuantity));
            return result;
        }

        @Override
        public OperationResult deleteOrder(long instrumentId, long sequenceNumber, long orderId) {
            record(List.of("deleteOrder", instrumentId, sequenceNumber, orderId));
            return result;
        }

        private void record(List<Object> call) {
            if (failure != null) {
                throw failure;
            }
            calls.add(call);
        }
    }
}
