package com.hft.gatewayin.acl.bitfinex;

import java.math.BigDecimal;
import java.util.List;
import java.util.Map;
import java.util.concurrent.atomic.AtomicBoolean;

import io.micrometer.core.instrument.simple.SimpleMeterRegistry;
import org.junit.jupiter.api.Test;
import org.mockito.InOrder;

import com.hft.gatewayin.metrics.GatewayMetrics;
import com.hft.marketdata.MarketDataListener;
import com.hft.marketdata.sbe.Side;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.Mockito.clearInvocations;
import static org.mockito.Mockito.inOrder;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.verifyNoMoreInteractions;

public class BitfinexSynchronizerTest {

    private static final long INSTRUMENT_ID = 7L;
    private static final String SYMBOL = "tBTCUSD";
    private static final long CHAN_ID = 100L;
    private static final long NEW_CHAN_ID = 200L;

    private final MarketDataListener listener = mock(MarketDataListener.class);
    private final AtomicBoolean snapshotRequested = new AtomicBoolean();
    private final BitfinexSynchronizer synchronizer = new BitfinexSynchronizer(
            Map.of(SYMBOL, new BitfinexTranslator(INSTRUMENT_ID, listener)),
            snapshotRequested,
            new GatewayMetrics(new SimpleMeterRegistry(), List.of(SYMBOL)));

    @Test
    void shouldApplySnapshotAndForwardUpdates() {
        synchronizer.onMessage(new SubscribedEvent(CHAN_ID, SYMBOL));
        synchronizer.onMessage(snapshot(CHAN_ID, 1L));
        synchronizer.onMessage(update(CHAN_ID, 2L, 11L));

        InOrder inOrder = inOrder(listener);
        verifySnapshot(inOrder);
        verifyOrderAdd(inOrder, 1L, 11L);
        verifyNoMoreInteractions(listener);
        assertFalse(snapshotRequested.get());
    }

    @Test
    void shouldCountHeartbeatsInSequence() {
        live();

        synchronizer.onMessage(new Heartbeat(CHAN_ID, 2L));
        synchronizer.onMessage(update(CHAN_ID, 3L, 11L));

        InOrder inOrder = inOrder(listener);
        verifyOrderAdd(inOrder, 1L, 11L);
        verifyNoMoreInteractions(listener);
        assertFalse(snapshotRequested.get());
    }

    @Test
    void shouldRequestSnapshotAndDropUpdatesOnSequenceGap() {
        live();

        synchronizer.onMessage(update(CHAN_ID, 3L, 11L));
        synchronizer.onMessage(update(CHAN_ID, 4L, 12L));

        assertTrue(snapshotRequested.get());
        verifyNoInteractions(listener);
    }

    @Test
    void shouldApplySnapshotFromNewConnectionAfterGap() {
        live();
        synchronizer.onMessage(update(CHAN_ID, 3L, 11L));
        snapshotRequested.set(false);

        synchronizer.onMessage(new SubscribedEvent(NEW_CHAN_ID, SYMBOL));
        synchronizer.onMessage(snapshot(NEW_CHAN_ID, 1L));
        synchronizer.onMessage(update(NEW_CHAN_ID, 2L, 12L));

        InOrder inOrder = inOrder(listener);
        verifySnapshot(inOrder);
        verifyOrderAdd(inOrder, 1L, 12L);
        verifyNoMoreInteractions(listener);
        assertFalse(snapshotRequested.get());
    }

    @Test
    void shouldRestartSequenceOnNewConnectionWithoutRequestingSnapshot() {
        live();
        synchronizer.onMessage(update(CHAN_ID, 2L, 11L));
        clearInvocations(listener);

        synchronizer.onMessage(new SubscribedEvent(NEW_CHAN_ID, SYMBOL));
        synchronizer.onMessage(snapshot(NEW_CHAN_ID, 1L));
        synchronizer.onMessage(update(CHAN_ID, 2L, 12L));

        InOrder inOrder = inOrder(listener);
        verifySnapshot(inOrder);
        verifyNoMoreInteractions(listener);
        assertFalse(snapshotRequested.get());
    }

    @Test
    void shouldRequestSnapshotAndDropUpdatesOnResynchronize() {
        live();

        synchronizer.resynchronize();
        synchronizer.onMessage(update(CHAN_ID, 2L, 11L));

        assertTrue(snapshotRequested.get());
        verifyNoInteractions(listener);
    }

    @Test
    void shouldAcceptConfWithSequenceNumbers() {
        synchronizer.onMessage(new ConfEvent("OK", 65536L));

        verifyNoInteractions(listener);
    }

    @Test
    void shouldRejectFailedConf() {
        assertThrows(IllegalStateException.class, () -> synchronizer.onMessage(new ConfEvent("FAILED", 65536L)));
    }

    @Test
    void shouldRejectConfWithoutSequenceNumbers() {
        assertThrows(IllegalStateException.class, () -> synchronizer.onMessage(new ConfEvent("OK", 0L)));
    }

    @Test
    void shouldRejectUnknownSymbol() {
        assertThrows(IllegalStateException.class,
                () -> synchronizer.onMessage(new SubscribedEvent(CHAN_ID, "tETHUSD")));
    }

    private void live() {
        synchronizer.onMessage(new SubscribedEvent(CHAN_ID, SYMBOL));
        synchronizer.onMessage(snapshot(CHAN_ID, 1L));
        clearInvocations(listener);
    }

    private static BookSnapshot snapshot(long chanId, long sequence) {
        return new BookSnapshot(chanId, List.of(order(10L)), sequence);
    }

    private static BookUpdate update(long chanId, long sequence, long orderId) {
        return new BookUpdate(chanId, order(orderId), sequence);
    }

    private static BitfinexOrder order(long orderId) {
        return new BitfinexOrder(orderId, new BigDecimal("100.00"), BigDecimal.ONE);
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
