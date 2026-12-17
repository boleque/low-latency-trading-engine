package com.hft.gatewayin.acl.coinbase;

import java.util.List;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.InOrder;

import com.hft.marketdata.MarketDataListener;

import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.Mockito.clearInvocations;
import static org.mockito.Mockito.inOrder;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.verifyNoMoreInteractions;

public class CoinbaseTranslatorTest {

    private static final long INSTRUMENT_ID = 7L;
    private static final String PRODUCT_ID = "BTC-USD";
    private static final String BID_UUID = "bid-uuid";
    private static final String SECOND_BID_UUID = "second-bid-uuid";
    private static final String ASK_UUID = "ask-uuid";
    private static final String NEW_UUID = "new-uuid";
    private static final String UNKNOWN_UUID = "unknown-uuid";

    private final MarketDataListener listener = mock(MarketDataListener.class);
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
        InOrder inOrder = inOrder(listener);
        inOrder.verify(listener).onSnapshotStart(INSTRUMENT_ID, 0L, 3L);
        inOrder.verify(listener).onSnapshotOrder(INSTRUMENT_ID, 1L, com.hft.marketdata.sbe.Side.BID, 10_000_000_000L, 20_000_000L);
        inOrder.verify(listener).onSnapshotOrder(INSTRUMENT_ID, 2L, com.hft.marketdata.sbe.Side.BID, 9_999_000_000L, 30_000_000L);
        inOrder.verify(listener).onSnapshotOrder(INSTRUMENT_ID, 3L, com.hft.marketdata.sbe.Side.ASK, 10_100_000_000L, 10_000_000L);
        inOrder.verify(listener).onSnapshotEnd(INSTRUMENT_ID, 0L);
        verifyNoMoreInteractions(listener);
    }

    @Test
    void shouldTranslateOpenToOrderAdd() {
        clearInvocations(listener);

        translator.onMessage(new OpenMessage(PRODUCT_ID, 101L, NEW_UUID, Side.SELL, "101.50", "0.05"));

        verify(listener).onOrderAdd(INSTRUMENT_ID, 1L, 4L, com.hft.marketdata.sbe.Side.ASK, 10_150_000_000L, 5_000_000L);
        verifyNoMoreInteractions(listener);
    }

    @Test
    void shouldTranslatePartialMatchToOrderModifyWithRemainingQuantity() {
        clearInvocations(listener);

        translator.onMessage(new MatchMessage(PRODUCT_ID, 101L, BID_UUID, "taker", Side.BUY, "100.00", "0.05"));

        verify(listener).onOrderModify(INSTRUMENT_ID, 1L, 1L, 15_000_000L);
        verifyNoMoreInteractions(listener);
    }

    @Test
    void shouldTranslateFullMatchToOrderDeleteAndSkipFollowingDone() {
        clearInvocations(listener);

        translator.onMessage(new MatchMessage(PRODUCT_ID, 101L, BID_UUID, "taker", Side.BUY, "100.00", "0.2"));
        translator.onMessage(new DoneMessage(PRODUCT_ID, 102L, BID_UUID, Side.BUY, "100.00", "0", "filled"));

        verify(listener).onOrderDelete(INSTRUMENT_ID, 1L, 1L);
        verifyNoMoreInteractions(listener);
    }

    @Test
    void shouldApplyConsecutiveMatchesToRemainingQuantity() {
        clearInvocations(listener);

        translator.onMessage(new MatchMessage(PRODUCT_ID, 101L, SECOND_BID_UUID, "taker", Side.BUY, "99.99", "0.1"));
        translator.onMessage(new MatchMessage(PRODUCT_ID, 102L, SECOND_BID_UUID, "taker", Side.BUY, "99.99", "0.2"));

        InOrder inOrder = inOrder(listener);
        inOrder.verify(listener).onOrderModify(INSTRUMENT_ID, 1L, 2L, 20_000_000L);
        inOrder.verify(listener).onOrderDelete(INSTRUMENT_ID, 2L, 2L);
        verifyNoMoreInteractions(listener);
    }

    @Test
    void shouldTranslateChangeToOrderModify() {
        clearInvocations(listener);

        translator.onMessage(new ChangeMessage(PRODUCT_ID, 101L, ASK_UUID, Side.SELL, "101.00", "0.1", "0.04"));

        verify(listener).onOrderModify(INSTRUMENT_ID, 1L, 3L, 4_000_000L);
        verifyNoMoreInteractions(listener);
    }

    @Test
    void shouldTranslateDoneToOrderDelete() {
        clearInvocations(listener);

        translator.onMessage(new DoneMessage(PRODUCT_ID, 101L, ASK_UUID, Side.SELL, "101.00", "0.1", "canceled"));

        verify(listener).onOrderDelete(INSTRUMENT_ID, 1L, 3L);
        verifyNoMoreInteractions(listener);
    }

    @Test
    void shouldSkipEventsForOrdersNotInBookWithoutAdvancingSequence() {
        clearInvocations(listener);

        translator.onMessage(new ReceivedMessage(PRODUCT_ID, 101L));
        translator.onMessage(new ActivateMessage(PRODUCT_ID, 102L));
        translator.onMessage(new MatchMessage(PRODUCT_ID, 103L, UNKNOWN_UUID, "taker", Side.BUY, "100.00", "0.1"));
        translator.onMessage(new ChangeMessage(PRODUCT_ID, 104L, UNKNOWN_UUID, Side.BUY, "100.00", "0.1", "0.05"));
        translator.onMessage(new DoneMessage(PRODUCT_ID, 105L, UNKNOWN_UUID, Side.BUY, "100.00", "0", "filled"));
        verifyNoInteractions(listener);

        translator.onMessage(new DoneMessage(PRODUCT_ID, 106L, ASK_UUID, Side.SELL, "101.00", "0.1", "canceled"));

        verify(listener).onOrderDelete(INSTRUMENT_ID, 1L, 3L);
        verifyNoMoreInteractions(listener);
    }

    @Test
    void shouldForgetPreviousOrdersAndResetSequenceOnNewSnapshot() {
        translator.onMessage(new OpenMessage(PRODUCT_ID, 101L, NEW_UUID, Side.BUY, "99.00", "1"));
        clearInvocations(listener);

        translator.onSnapshot(new OrderBookSnapshot(200L,
                List.of(new SnapshotOrder("98.00", "0.5", NEW_UUID)), List.of()));
        translator.onMessage(new DoneMessage(PRODUCT_ID, 201L, BID_UUID, Side.BUY, "100.00", "0.2", "canceled"));
        translator.onMessage(new DoneMessage(PRODUCT_ID, 202L, NEW_UUID, Side.BUY, "98.00", "0.5", "canceled"));

        InOrder inOrder = inOrder(listener);
        inOrder.verify(listener).onSnapshotStart(INSTRUMENT_ID, 0L, 1L);
        inOrder.verify(listener).onSnapshotOrder(INSTRUMENT_ID, 5L, com.hft.marketdata.sbe.Side.BID, 9_800_000_000L, 50_000_000L);
        inOrder.verify(listener).onSnapshotEnd(INSTRUMENT_ID, 0L);
        inOrder.verify(listener).onOrderDelete(INSTRUMENT_ID, 1L, 5L);
        verifyNoMoreInteractions(listener);
    }

    @Test
    void shouldRejectValueWithMorePrecisionThanScale() {
        assertThrows(ArithmeticException.class, () -> translator.onMessage(
                new OpenMessage(PRODUCT_ID, 101L, NEW_UUID, Side.BUY, "100.00", "0.000000001")));
    }
}
