package com.hft.gatewayin.acl.coinbase;

import java.util.ArrayDeque;
import java.util.List;
import java.util.Queue;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

public class CoinbaseSynchronizerTest {

    private static final long INSTRUMENT_ID = 7L;
    private static final String PRODUCT_ID = "BTC-USD";

    private final RecordingMarketDataListener listener = new RecordingMarketDataListener();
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
            new CoinbaseTranslator(INSTRUMENT_ID, listener));

    @Test
    void shouldLoadSnapshotOnFirstMessageAndDropMessagesAlreadyInSnapshot() {
        snapshots.add(snapshot(103L));

        synchronizer.onMessage(open(101L, "a"));
        synchronizer.onMessage(open(102L, "b"));
        synchronizer.onMessage(open(103L, "c"));

        assertEquals(1, snapshotRequests);
        assertEquals(List.of(snapshotStart(0L), snapshotEnd(0L)), listener.calls);
    }

    @Test
    void shouldForwardMessagesFollowingSnapshotInOrder() {
        snapshots.add(snapshot(103L));

        synchronizer.onMessage(open(102L, "a"));
        synchronizer.onMessage(open(104L, "b"));
        synchronizer.onMessage(new ReceivedMessage(PRODUCT_ID, 105L));
        synchronizer.onMessage(open(106L, "c"));

        assertEquals(List.of(snapshotStart(0L), snapshotEnd(0L), orderAdd(1L, 1L), orderAdd(2L, 2L)),
                listener.calls);
    }

    @Test
    void shouldDropRepeatedMessageInLiveState() {
        snapshots.add(snapshot(103L));
        synchronizer.onMessage(open(104L, "a"));
        listener.calls.clear();

        synchronizer.onMessage(open(104L, "a"));
        synchronizer.onMessage(open(103L, "b"));

        assertEquals(1, snapshotRequests);
        assertEquals(List.of(), listener.calls);
    }

    @Test
    void shouldReloadSnapshotOnSequenceGap() {
        snapshots.add(snapshot(103L));
        snapshots.add(snapshot(110L));
        synchronizer.onMessage(open(104L, "a"));
        listener.calls.clear();

        synchronizer.onMessage(open(106L, "b"));
        synchronizer.onMessage(open(110L, "c"));
        synchronizer.onMessage(open(111L, "d"));

        assertEquals(2, snapshotRequests);
        assertEquals(List.of(snapshotStart(0L), snapshotEnd(0L), orderAdd(1L, 2L)), listener.calls);
    }

    @Test
    void shouldForwardGapMessageWhenReloadedSnapshotPrecedesIt() {
        snapshots.add(snapshot(103L));
        snapshots.add(snapshot(105L));
        synchronizer.onMessage(open(104L, "a"));
        listener.calls.clear();

        synchronizer.onMessage(open(106L, "b"));

        assertEquals(List.of(snapshotStart(0L), snapshotEnd(0L), orderAdd(1L, 2L)), listener.calls);
    }

    @Test
    void shouldSkipLaggingSnapshotAndLoadNewerOneOnNextMessage() {
        snapshots.add(snapshot(103L));
        snapshots.add(snapshot(104L));
        snapshots.add(snapshot(107L));
        synchronizer.onMessage(open(103L, "a"));
        listener.calls.clear();

        synchronizer.onMessage(open(106L, "b"));
        synchronizer.onMessage(open(108L, "c"));

        assertEquals(3, snapshotRequests);
        assertEquals(List.of(snapshotStart(0L), snapshotEnd(0L), orderAdd(1L, 1L)), listener.calls);
    }

    @Test
    void shouldNotPublishLaggingSnapshotOnFirstMessage() {
        snapshots.add(snapshot(100L));
        snapshots.add(snapshot(105L));

        synchronizer.onMessage(open(105L, "a"));
        assertEquals(List.of(), listener.calls);

        synchronizer.onMessage(open(106L, "b"));

        assertEquals(2, snapshotRequests);
        assertEquals(List.of(snapshotStart(0L), snapshotEnd(0L), orderAdd(1L, 1L)), listener.calls);
    }

    @Test
    void shouldReloadSnapshotOnNextMessageAfterResynchronize() {
        snapshots.add(snapshot(103L));
        snapshots.add(snapshot(120L));
        synchronizer.onMessage(open(104L, "a"));
        listener.calls.clear();

        synchronizer.resynchronize();
        synchronizer.onMessage(open(105L, "b"));
        synchronizer.onMessage(open(121L, "c"));

        assertEquals(2, snapshotRequests);
        assertEquals(List.of(snapshotStart(0L), snapshotEnd(0L), orderAdd(1L, 2L)), listener.calls);
    }

    @Test
    void shouldRetrySnapshotOnNextMessageAfterFailure() {
        assertThrows(IllegalStateException.class, () -> synchronizer.onMessage(open(101L, "a")));
        snapshots.add(snapshot(101L));

        synchronizer.onMessage(open(102L, "b"));

        assertEquals(2, snapshotRequests);
        assertEquals(List.of(snapshotStart(0L), snapshotEnd(0L), orderAdd(1L, 1L)), listener.calls);
    }

    private static OrderBookSnapshot snapshot(long sequence) {
        return new OrderBookSnapshot(sequence, List.of(), List.of());
    }

    private static OpenMessage open(long sequence, String orderId) {
        return new OpenMessage(PRODUCT_ID, sequence, orderId, Side.BUY, "100.00", "1");
    }

    private static List<Object> snapshotStart(long sequenceNumber) {
        return List.of("snapshotStart", INSTRUMENT_ID, sequenceNumber, 0L);
    }

    private static List<Object> snapshotEnd(long sequenceNumber) {
        return List.of("snapshotEnd", INSTRUMENT_ID, sequenceNumber);
    }

    private static List<Object> orderAdd(long sequenceNumber, long orderId) {
        return List.of("orderAdd", INSTRUMENT_ID, sequenceNumber, orderId, com.hft.marketdata.sbe.Side.BID,
                10_000_000_000L, 100_000_000L);
    }
}
