package com.hft.gatewayin.acl.coinbase;

import java.util.ArrayDeque;
import java.util.List;
import java.util.Queue;

import io.micrometer.core.instrument.simple.SimpleMeterRegistry;
import org.junit.jupiter.api.Test;
import org.mockito.InOrder;

import com.hft.gatewayin.metrics.GatewayMetrics;
import com.hft.marketdata.MarketDataListener;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.Mockito.clearInvocations;
import static org.mockito.Mockito.inOrder;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.verifyNoMoreInteractions;

public class CoinbaseSynchronizerTest {

    private static final long INSTRUMENT_ID = 7L;
    private static final String PRODUCT_ID = "BTC-USD";

    private final MarketDataListener listener = mock(MarketDataListener.class);
    private final Queue<OrderBookSnapshot> snapshots = new ArrayDeque<>();
    private int snapshotRequests;
    private final CoinbaseSynchronizer synchronizer = new CoinbaseSynchronizer(
            () -> {
                snapshotRequests++;
                OrderBookSnapshot snapshot = snapshots.poll();
                if (snapshot == null) {
                    throw new IllegalStateException("Snapshot unavailable");
                }
                return snapshot;
            },
            new CoinbaseTranslator(INSTRUMENT_ID, listener),
            PRODUCT_ID,
            new GatewayMetrics(new SimpleMeterRegistry(), List.of(PRODUCT_ID)));

    @Test
    void shouldLoadSnapshotOnFirstMessageAndDropMessagesAlreadyInSnapshot() {
        snapshots.add(snapshot(103L));

        synchronizer.onMessage(open(101L, "a"));
        synchronizer.onMessage(open(102L, "b"));
        synchronizer.onMessage(open(103L, "c"));

        assertEquals(1, snapshotRequests);
        InOrder inOrder = inOrder(listener);
        verifyEmptySnapshot(inOrder);
        verifyNoMoreInteractions(listener);
    }

    @Test
    void shouldForwardMessagesFollowingSnapshotInOrder() {
        snapshots.add(snapshot(103L));

        synchronizer.onMessage(open(102L, "a"));
        synchronizer.onMessage(open(104L, "b"));
        synchronizer.onMessage(new ReceivedMessage(PRODUCT_ID, 105L));
        synchronizer.onMessage(open(106L, "c"));

        InOrder inOrder = inOrder(listener);
        verifyEmptySnapshot(inOrder);
        verifyOrderAdd(inOrder, 1L, 1L);
        verifyOrderAdd(inOrder, 2L, 2L);
        verifyNoMoreInteractions(listener);
    }

    @Test
    void shouldDropRepeatedMessageInLiveState() {
        snapshots.add(snapshot(103L));
        synchronizer.onMessage(open(104L, "a"));
        clearInvocations(listener);

        synchronizer.onMessage(open(104L, "a"));
        synchronizer.onMessage(open(103L, "b"));

        assertEquals(1, snapshotRequests);
        verifyNoInteractions(listener);
    }

    @Test
    void shouldReloadSnapshotOnSequenceGap() {
        snapshots.add(snapshot(103L));
        snapshots.add(snapshot(110L));
        synchronizer.onMessage(open(104L, "a"));
        clearInvocations(listener);

        synchronizer.onMessage(open(106L, "b"));
        synchronizer.onMessage(open(110L, "c"));
        synchronizer.onMessage(open(111L, "d"));

        assertEquals(2, snapshotRequests);
        InOrder inOrder = inOrder(listener);
        verifyEmptySnapshot(inOrder);
        verifyOrderAdd(inOrder, 1L, 2L);
        verifyNoMoreInteractions(listener);
    }

    @Test
    void shouldForwardGapMessageWhenReloadedSnapshotPrecedesIt() {
        snapshots.add(snapshot(103L));
        snapshots.add(snapshot(105L));
        synchronizer.onMessage(open(104L, "a"));
        clearInvocations(listener);

        synchronizer.onMessage(open(106L, "b"));

        InOrder inOrder = inOrder(listener);
        verifyEmptySnapshot(inOrder);
        verifyOrderAdd(inOrder, 1L, 2L);
        verifyNoMoreInteractions(listener);
    }

    @Test
    void shouldSkipLaggingSnapshotAndLoadNewerOneOnNextMessage() {
        snapshots.add(snapshot(103L));
        snapshots.add(snapshot(104L));
        snapshots.add(snapshot(107L));
        synchronizer.onMessage(open(103L, "a"));
        clearInvocations(listener);

        synchronizer.onMessage(open(106L, "b"));
        synchronizer.onMessage(open(108L, "c"));

        assertEquals(3, snapshotRequests);
        InOrder inOrder = inOrder(listener);
        verifyEmptySnapshot(inOrder);
        verifyOrderAdd(inOrder, 1L, 1L);
        verifyNoMoreInteractions(listener);
    }

    @Test
    void shouldNotPublishLaggingSnapshotOnFirstMessage() {
        snapshots.add(snapshot(100L));
        snapshots.add(snapshot(105L));

        synchronizer.onMessage(open(105L, "a"));
        verifyNoInteractions(listener);

        synchronizer.onMessage(open(106L, "b"));

        assertEquals(2, snapshotRequests);
        InOrder inOrder = inOrder(listener);
        verifyEmptySnapshot(inOrder);
        verifyOrderAdd(inOrder, 1L, 1L);
        verifyNoMoreInteractions(listener);
    }

    @Test
    void shouldReloadSnapshotOnNextMessageAfterResynchronize() {
        snapshots.add(snapshot(103L));
        snapshots.add(snapshot(120L));
        synchronizer.onMessage(open(104L, "a"));
        clearInvocations(listener);

        synchronizer.resynchronize();
        synchronizer.onMessage(open(105L, "b"));
        synchronizer.onMessage(open(121L, "c"));

        assertEquals(2, snapshotRequests);
        InOrder inOrder = inOrder(listener);
        verifyEmptySnapshot(inOrder);
        verifyOrderAdd(inOrder, 1L, 2L);
        verifyNoMoreInteractions(listener);
    }

    @Test
    void shouldRetrySnapshotOnNextMessageAfterFailure() {
        assertThrows(IllegalStateException.class, () -> synchronizer.onMessage(open(101L, "a")));
        snapshots.add(snapshot(101L));

        synchronizer.onMessage(open(102L, "b"));

        assertEquals(2, snapshotRequests);
        InOrder inOrder = inOrder(listener);
        verifyEmptySnapshot(inOrder);
        verifyOrderAdd(inOrder, 1L, 1L);
        verifyNoMoreInteractions(listener);
    }

    private static OrderBookSnapshot snapshot(long sequence) {
        return new OrderBookSnapshot(sequence, List.of(), List.of());
    }

    private static OpenMessage open(long sequence, String orderId) {
        return new OpenMessage(PRODUCT_ID, sequence, orderId, Side.BUY, "100.00", "1");
    }

    private void verifyEmptySnapshot(InOrder inOrder) {
        inOrder.verify(listener).onSnapshotStart(INSTRUMENT_ID, 0L, 0L);
        inOrder.verify(listener).onSnapshotEnd(INSTRUMENT_ID, 0L);
    }

    private void verifyOrderAdd(InOrder inOrder, long sequenceNumber, long orderId) {
        inOrder.verify(listener).onOrderAdd(INSTRUMENT_ID, sequenceNumber, orderId, com.hft.marketdata.sbe.Side.BID,
                10_000_000_000L, 100_000_000L);
    }
}
