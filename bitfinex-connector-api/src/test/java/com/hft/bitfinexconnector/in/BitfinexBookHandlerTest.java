package com.hft.bitfinexconnector.in;

import java.util.List;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.function.LongConsumer;

import org.junit.jupiter.api.Test;
import org.mockito.InOrder;

import com.hft.marketdata.MarketDataListener;
import com.hft.marketdata.sbe.Side;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.Mockito.clearInvocations;
import static org.mockito.Mockito.inOrder;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.verifyNoMoreInteractions;

class BitfinexBookHandlerTest {

    private static final long INSTRUMENT_ID = 7L;
    private static final long CHAN_ID = 100L;
    private static final long NEW_CHAN_ID = 200L;

    private final MarketDataListener listener = mock(MarketDataListener.class);
    private final LongConsumer snapshotLoaded = mock(LongConsumer.class);
    private final Runnable sequenceGapDetected = mock(Runnable.class);
    private final AtomicBoolean snapshotRequested = new AtomicBoolean();
    private final BitfinexBookHandler handler = new BitfinexBookHandler(
            List.of(INSTRUMENT_ID),
            listener,
            snapshotRequested,
            snapshotLoaded,
            sequenceGapDetected);

    @Test
    void shouldApplySnapshotAndForwardUpdates() {
        handler.onSubscribed(CHAN_ID, INSTRUMENT_ID);
        snapshot(CHAN_ID, 1L);
        update(CHAN_ID, 2L, 11L);

        InOrder inOrder = inOrder(listener);
        verifySnapshot(inOrder);
        verifyOrderAdd(inOrder, 1L, 11L);
        verifyNoMoreInteractions(listener);
        verify(snapshotLoaded).accept(INSTRUMENT_ID);
        assertFalse(snapshotRequested.get());
    }

    @Test
    void shouldCountHeartbeatsInSequence() {
        live();

        handler.onHeartbeat(CHAN_ID, 2L);
        update(CHAN_ID, 3L, 11L);

        InOrder inOrder = inOrder(listener);
        verifyOrderAdd(inOrder, 1L, 11L);
        verifyNoMoreInteractions(listener);
        assertFalse(snapshotRequested.get());
    }

    @Test
    void shouldRequestSnapshotAndDropUpdatesOnSequenceGap() {
        live();

        update(CHAN_ID, 3L, 11L);
        update(CHAN_ID, 4L, 12L);

        assertTrue(snapshotRequested.get());
        verify(sequenceGapDetected).run();
        verifyNoInteractions(listener);
    }

    @Test
    void shouldApplySnapshotFromNewConnectionAfterGap() {
        live();
        update(CHAN_ID, 3L, 11L);
        snapshotRequested.set(false);

        handler.onSubscribed(NEW_CHAN_ID, INSTRUMENT_ID);
        snapshot(NEW_CHAN_ID, 1L);
        update(NEW_CHAN_ID, 2L, 12L);

        InOrder inOrder = inOrder(listener);
        verifySnapshot(inOrder);
        verifyOrderAdd(inOrder, 1L, 12L);
        verifyNoMoreInteractions(listener);
        assertFalse(snapshotRequested.get());
    }

    @Test
    void shouldRestartSequenceOnNewConnectionWithoutRequestingSnapshot() {
        live();
        update(CHAN_ID, 2L, 11L);
        clearInvocations(listener);

        handler.onSubscribed(NEW_CHAN_ID, INSTRUMENT_ID);
        snapshot(NEW_CHAN_ID, 1L);
        update(CHAN_ID, 2L, 12L);

        InOrder inOrder = inOrder(listener);
        verifySnapshot(inOrder);
        verifyNoMoreInteractions(listener);
        assertFalse(snapshotRequested.get());
    }

    @Test
    void shouldRequestSnapshotAndDropUpdatesOnResynchronize() {
        live();

        handler.resynchronize();
        update(CHAN_ID, 2L, 11L);

        assertTrue(snapshotRequested.get());
        verifyNoInteractions(sequenceGapDetected);
        verifyNoInteractions(listener);
    }

    @Test
    void shouldDropUpdatesAfterResetWithoutRequestingSnapshot() {
        live();

        handler.reset();
        update(CHAN_ID, 2L, 11L);

        assertFalse(snapshotRequested.get());
        verifyNoInteractions(listener);
    }

    @Test
    void shouldAcceptConfWithSequenceNumbers() {
        handler.onConf(true, 65536L);

        verifyNoInteractions(listener);
    }

    @Test
    void shouldRejectFailedConf() {
        assertThrows(IllegalStateException.class, () -> handler.onConf(false, 65536L));
    }

    @Test
    void shouldRejectConfWithoutSequenceNumbers() {
        assertThrows(IllegalStateException.class, () -> handler.onConf(true, 0L));
    }

    @Test
    void shouldRejectUnknownInstrument() {
        assertThrows(IllegalStateException.class, () -> handler.onSubscribed(CHAN_ID, 8L));
    }

    private void live() {
        handler.onSubscribed(CHAN_ID, INSTRUMENT_ID);
        snapshot(CHAN_ID, 1L);
        clearInvocations(listener);
    }

    private void snapshot(long chanId, long sequence) {
        handler.onSnapshotStart(chanId, sequence, 1);
        handler.onSnapshotOrder(10L, 10_000_000_000L, 100_000_000L);
        handler.onSnapshotEnd();
    }

    private void update(long chanId, long sequence, long orderId) {
        handler.onUpdate(chanId, sequence, orderId, 10_000_000_000L, 100_000_000L);
    }

    private void verifySnapshot(InOrder inOrder) {
        inOrder.verify(listener).onSnapshotStart(INSTRUMENT_ID, 0L, 1L);
        inOrder.verify(listener).onSnapshotOrder(INSTRUMENT_ID, 10L, Side.BID, 10_000_000_000L, 100_000_000L);
        inOrder.verify(listener).onSnapshotEnd(INSTRUMENT_ID, 0L);
    }

    private void verifyOrderAdd(InOrder inOrder, long sequenceNumber, long orderId) {
        inOrder.verify(listener).onOrderAdd(INSTRUMENT_ID, sequenceNumber, orderId, Side.BID,
                10_000_000_000L, 100_000_000L);
    }
}
