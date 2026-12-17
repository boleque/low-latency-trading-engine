package com.hft.gatewayin;

import java.util.ArrayList;
import java.util.ArrayDeque;
import java.util.List;
import java.util.Map;
import java.util.Queue;

import org.agrona.concurrent.OneToOneConcurrentArrayQueue;
import org.junit.jupiter.api.Test;
import org.mockito.InOrder;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.hft.gatewayin.acl.coinbase.CoinbaseSynchronizer;
import com.hft.gatewayin.acl.coinbase.CoinbaseTranslator;
import com.hft.gatewayin.acl.coinbase.OrderBookSnapshot;
import com.hft.gatewayin.acl.coinbase.RequestThrottledException;
import com.hft.marketdata.MarketDataListener;
import com.hft.marketdata.sbe.Side;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.Mockito.clearInvocations;
import static org.mockito.Mockito.inOrder;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.verifyNoMoreInteractions;

public class GatewayAgentTest {

    private static final long INSTRUMENT_ID = 7L;
    private static final long SECOND = 1_000_000_000L;

    private final OneToOneConcurrentArrayQueue<String> queue = new OneToOneConcurrentArrayQueue<>(64);
    private final MarketDataListener published = mock(MarketDataListener.class);
    private final Queue<OrderBookSnapshot> snapshots = new ArrayDeque<>();
    private final List<Throwable> errors = new ArrayList<>();
    private int snapshotRequests;
    private boolean engineConnected = true;

    private final GatewayAgent agent = new GatewayAgent(
            queue,
            new ObjectMapper(),
            Map.of("BTC-USD", new CoinbaseSynchronizer(this::nextSnapshot,
                    new CoinbaseTranslator(INSTRUMENT_ID, published))),
            () -> engineConnected,
            10,
            errors::add);

    @Test
    void shouldTranslateQueuedMessagesAndPublishThem() {
        snapshots.add(new OrderBookSnapshot(100L, List.of(), List.of()));
        queue.offer(open(101L, "a"));

        agent.doWork();

        InOrder inOrder = inOrder(published);
        inOrder.verify(published).onSnapshotStart(INSTRUMENT_ID, 0L, 0L);
        inOrder.verify(published).onSnapshotEnd(INSTRUMENT_ID, 0L);
        inOrder.verify(published).onOrderAdd(INSTRUMENT_ID, 1L, 1L, Side.BID, 10_000_000_000L, 100_000_000L);
        verifyNoMoreInteractions(published);
        assertTrue(errors.isEmpty());
    }

    @Test
    void shouldIgnoreSubscriptionsAndReportCoinbaseErrors() {
        queue.offer("{\"type\":\"subscriptions\",\"channels\":[{\"name\":\"full\",\"product_ids\":[\"BTC-USD\"]}]}");
        queue.offer("{\"type\":\"error\",\"message\":\"Failed to subscribe\",\"reason\":\"invalid signature\"}");

        agent.doWork();

        assertEquals(1, errors.size());
        assertEquals("Coinbase error: Failed to subscribe, reason: invalid signature", errors.get(0).getMessage());
        verifyNoInteractions(published);
    }

    @Test
    void shouldReportBadMessagesAndContinueProcessing() {
        snapshots.add(new OrderBookSnapshot(100L, List.of(), List.of()));
        queue.offer("not json");
        queue.offer("{\"type\":\"open\",\"product_id\":\"ETH-USD\",\"sequence\":1}");
        queue.offer(open(101L, "a"));

        agent.doWork();

        assertEquals(2, errors.size());
        assertEquals("Unknown Coinbase product: ETH-USD", errors.get(1).getMessage());
        InOrder inOrder = inOrder(published);
        inOrder.verify(published).onSnapshotStart(INSTRUMENT_ID, 0L, 0L);
        inOrder.verify(published).onSnapshotEnd(INSTRUMENT_ID, 0L);
        inOrder.verify(published).onOrderAdd(INSTRUMENT_ID, 1L, 1L, Side.BID, 10_000_000_000L, 100_000_000L);
        verifyNoMoreInteractions(published);
    }

    @Test
    void shouldSkipThrottledSnapshotRequestsWithoutReportingErrors() {
        queue.offer(open(101L, "a"));
        queue.offer(open(102L, "b"));

        agent.doWork();

        assertEquals(2, snapshotRequests);
        assertTrue(errors.isEmpty());
        verifyNoInteractions(published);
    }

    @Test
    void shouldDiscardMessagesWhileEngineIsDisconnectedAndResynchronizeAfterwards() {
        snapshots.add(new OrderBookSnapshot(100L, List.of(), List.of()));
        snapshots.add(new OrderBookSnapshot(110L, List.of(), List.of()));
        queue.offer(open(101L, "a"));
        agent.doWork();
        clearInvocations(published);

        engineConnected = false;
        queue.offer(open(102L, "b"));
        agent.doWork();
        assertTrue(queue.isEmpty());
        verifyNoInteractions(published);

        engineConnected = true;
        queue.offer(open(111L, "c"));
        agent.doWork();

        assertEquals(2, snapshotRequests);
        InOrder inOrder = inOrder(published);
        inOrder.verify(published).onSnapshotStart(INSTRUMENT_ID, 0L, 0L);
        inOrder.verify(published).onSnapshotEnd(INSTRUMENT_ID, 0L);
        inOrder.verify(published).onOrderAdd(INSTRUMENT_ID, 1L, 2L, Side.BID, 10_000_000_000L, 100_000_000L);
        verifyNoMoreInteractions(published);
    }

    private OrderBookSnapshot nextSnapshot() {
        snapshotRequests++;
        OrderBookSnapshot snapshot = snapshots.poll();
        if (snapshot == null) {
            throw new RequestThrottledException(SECOND);
        }
        return snapshot;
    }

    private static String open(long sequence, String orderId) {
        return "{\"type\":\"open\",\"product_id\":\"BTC-USD\",\"sequence\":" + sequence + ",\"order_id\":\""
                + orderId + "\",\"side\":\"buy\",\"price\":\"100.00\",\"remaining_size\":\"1\"}";
    }
}
