package com.hft.gatewayin.acl.coinbase;

import java.util.ArrayList;
import java.util.List;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import com.hft.marketdata.MarketDataListener;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

public class CoinbaseTranslatorTest {

    private static final long INSTRUMENT_ID = 7L;
    private static final String PRODUCT_ID = "BTC-USD";
    private static final String BID_UUID = "bid-uuid";
    private static final String SECOND_BID_UUID = "second-bid-uuid";
    private static final String ASK_UUID = "ask-uuid";
    private static final String NEW_UUID = "new-uuid";
    private static final String UNKNOWN_UUID = "unknown-uuid";

    private final RecordingListener listener = new RecordingListener();
    private final CoinbaseTranslator translator = new CoinbaseTranslator(INSTRUMENT_ID, listener);

    @BeforeEach
    void setUp() {
        translator.onSnapshot(new OrderBookSnapshot(100L,
                List.of(new SnapshotOrder("100.00", "0.2", BID_UUID),
                        new SnapshotOrder("99.99", "0.3", SECOND_BID_UUID)),
                List.of(new SnapshotOrder("101.00", "0.1", ASK_UUID))));
    }

    @Test
    void shouldTranslateSnapshotWithScaledValuesAndNewOrderIds() {
        assertEquals(List.of(
                List.of("snapshotStart", INSTRUMENT_ID, 0L, 3L),
                List.of("snapshotOrder", INSTRUMENT_ID, 1L, com.hft.marketdata.sbe.Side.BID, 10_000_000_000L, 20_000_000L),
                List.of("snapshotOrder", INSTRUMENT_ID, 2L, com.hft.marketdata.sbe.Side.BID, 9_999_000_000L, 30_000_000L),
                List.of("snapshotOrder", INSTRUMENT_ID, 3L, com.hft.marketdata.sbe.Side.ASK, 10_100_000_000L, 10_000_000L),
                List.of("snapshotEnd", INSTRUMENT_ID, 0L)), listener.calls);
    }

    @Test
    void shouldTranslateOpenToOrderAdd() {
        listener.calls.clear();

        translator.onMessage(new OpenMessage(PRODUCT_ID, 101L, NEW_UUID, Side.SELL, "101.50", "0.05"));

        assertEquals(List.of(List.of("orderAdd", INSTRUMENT_ID, 1L, 4L, com.hft.marketdata.sbe.Side.ASK,
                10_150_000_000L, 5_000_000L)), listener.calls);
    }

    @Test
    void shouldTranslatePartialMatchToOrderModifyWithRemainingQuantity() {
        listener.calls.clear();

        translator.onMessage(new MatchMessage(PRODUCT_ID, 101L, BID_UUID, "taker", Side.BUY, "100.00", "0.05"));

        assertEquals(List.of(List.of("orderModify", INSTRUMENT_ID, 1L, 1L, 15_000_000L)), listener.calls);
    }

    @Test
    void shouldTranslateFullMatchToOrderDeleteAndSkipFollowingDone() {
        listener.calls.clear();

        translator.onMessage(new MatchMessage(PRODUCT_ID, 101L, BID_UUID, "taker", Side.BUY, "100.00", "0.2"));
        translator.onMessage(new DoneMessage(PRODUCT_ID, 102L, BID_UUID, Side.BUY, "100.00", "0", "filled"));

        assertEquals(List.of(List.of("orderDelete", INSTRUMENT_ID, 1L, 1L)), listener.calls);
    }

    @Test
    void shouldApplyConsecutiveMatchesToRemainingQuantity() {
        listener.calls.clear();

        translator.onMessage(new MatchMessage(PRODUCT_ID, 101L, SECOND_BID_UUID, "taker", Side.BUY, "99.99", "0.1"));
        translator.onMessage(new MatchMessage(PRODUCT_ID, 102L, SECOND_BID_UUID, "taker", Side.BUY, "99.99", "0.2"));

        assertEquals(List.of(
                List.of("orderModify", INSTRUMENT_ID, 1L, 2L, 20_000_000L),
                List.of("orderDelete", INSTRUMENT_ID, 2L, 2L)), listener.calls);
    }

    @Test
    void shouldTranslateChangeToOrderModify() {
        listener.calls.clear();

        translator.onMessage(new ChangeMessage(PRODUCT_ID, 101L, ASK_UUID, Side.SELL, "101.00", "0.1", "0.04"));

        assertEquals(List.of(List.of("orderModify", INSTRUMENT_ID, 1L, 3L, 4_000_000L)), listener.calls);
    }

    @Test
    void shouldTranslateDoneToOrderDelete() {
        listener.calls.clear();

        translator.onMessage(new DoneMessage(PRODUCT_ID, 101L, ASK_UUID, Side.SELL, "101.00", "0.1", "canceled"));

        assertEquals(List.of(List.of("orderDelete", INSTRUMENT_ID, 1L, 3L)), listener.calls);
    }

    @Test
    void shouldSkipEventsForOrdersNotInBookWithoutAdvancingSequence() {
        listener.calls.clear();

        translator.onMessage(new ReceivedMessage(PRODUCT_ID, 101L));
        translator.onMessage(new ActivateMessage(PRODUCT_ID, 102L));
        translator.onMessage(new MatchMessage(PRODUCT_ID, 103L, UNKNOWN_UUID, "taker", Side.BUY, "100.00", "0.1"));
        translator.onMessage(new ChangeMessage(PRODUCT_ID, 104L, UNKNOWN_UUID, Side.BUY, "100.00", "0.1", "0.05"));
        translator.onMessage(new DoneMessage(PRODUCT_ID, 105L, UNKNOWN_UUID, Side.BUY, "100.00", "0", "filled"));
        assertTrue(listener.calls.isEmpty());

        translator.onMessage(new DoneMessage(PRODUCT_ID, 106L, ASK_UUID, Side.SELL, "101.00", "0.1", "canceled"));

        assertEquals(List.of(List.of("orderDelete", INSTRUMENT_ID, 1L, 3L)), listener.calls);
    }

    @Test
    void shouldForgetPreviousOrdersAndResetSequenceOnNewSnapshot() {
        translator.onMessage(new OpenMessage(PRODUCT_ID, 101L, NEW_UUID, Side.BUY, "99.00", "1"));
        listener.calls.clear();

        translator.onSnapshot(new OrderBookSnapshot(200L,
                List.of(new SnapshotOrder("98.00", "0.5", NEW_UUID)), List.of()));
        translator.onMessage(new DoneMessage(PRODUCT_ID, 201L, BID_UUID, Side.BUY, "100.00", "0.2", "canceled"));
        translator.onMessage(new DoneMessage(PRODUCT_ID, 202L, NEW_UUID, Side.BUY, "98.00", "0.5", "canceled"));

        assertEquals(List.of(
                List.of("snapshotStart", INSTRUMENT_ID, 0L, 1L),
                List.of("snapshotOrder", INSTRUMENT_ID, 5L, com.hft.marketdata.sbe.Side.BID, 9_800_000_000L, 50_000_000L),
                List.of("snapshotEnd", INSTRUMENT_ID, 0L),
                List.of("orderDelete", INSTRUMENT_ID, 1L, 5L)), listener.calls);
    }

    @Test
    void shouldRejectValueWithMorePrecisionThanScale() {
        assertThrows(ArithmeticException.class, () -> translator.onMessage(
                new OpenMessage(PRODUCT_ID, 101L, NEW_UUID, Side.BUY, "100.00", "0.000000001")));
    }

    private static final class RecordingListener implements MarketDataListener {

        private final List<List<Object>> calls = new ArrayList<>();

        @Override
        public void onOrderAdd(long instrumentId, long sequenceNumber, long orderId,
                               com.hft.marketdata.sbe.Side side, long price, long quantity) {
            calls.add(List.of("orderAdd", instrumentId, sequenceNumber, orderId, side, price, quantity));
        }

        @Override
        public void onOrderModify(long instrumentId, long sequenceNumber, long orderId, long quantity) {
            calls.add(List.of("orderModify", instrumentId, sequenceNumber, orderId, quantity));
        }

        @Override
        public void onOrderDelete(long instrumentId, long sequenceNumber, long orderId) {
            calls.add(List.of("orderDelete", instrumentId, sequenceNumber, orderId));
        }

        @Override
        public void onSnapshotStart(long instrumentId, long sequenceNumber, long expectedOrderCount) {
            calls.add(List.of("snapshotStart", instrumentId, sequenceNumber, expectedOrderCount));
        }

        @Override
        public void onSnapshotOrder(long instrumentId, long orderId, com.hft.marketdata.sbe.Side side,
                                    long price, long quantity) {
            calls.add(List.of("snapshotOrder", instrumentId, orderId, side, price, quantity));
        }

        @Override
        public void onSnapshotEnd(long instrumentId, long sequenceNumber) {
            calls.add(List.of("snapshotEnd", instrumentId, sequenceNumber));
        }

        @Override
        public void onUnknown(int schemaId, int templateId) {
            calls.add(List.of("unknown", schemaId, templateId));
        }

        @Override
        public void onMalformed(int templateId, int length) {
            calls.add(List.of("malformed", templateId, length));
        }
    }
}
