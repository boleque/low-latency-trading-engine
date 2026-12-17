package com.hft.gatewayin;

import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.ArrayList;
import java.util.ArrayDeque;
import java.util.Base64;
import java.util.List;
import java.util.Map;
import java.util.Queue;

import org.agrona.concurrent.OneToOneConcurrentArrayQueue;
import org.junit.jupiter.api.Test;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.hft.gatewayin.acl.coinbase.CoinbaseCredentials;
import com.hft.gatewayin.acl.coinbase.CoinbaseSynchronizer;
import com.hft.gatewayin.acl.coinbase.CoinbaseTranslator;
import com.hft.gatewayin.acl.coinbase.CoinbaseWebSocketClient;
import com.hft.gatewayin.acl.coinbase.OrderBookSnapshot;
import com.hft.gatewayin.acl.coinbase.RecordingMarketDataListener;
import com.hft.gatewayin.acl.coinbase.RequestThrottledException;
import com.hft.marketdata.sbe.Side;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertTrue;

public class GatewayAgentTest {

    private static final long INSTRUMENT_ID = 7L;
    private static final long SECOND = 1_000_000_000L;
    private static final CoinbaseCredentials CREDENTIALS = new CoinbaseCredentials(
            "key", Base64.getEncoder().encodeToString("secret".getBytes(StandardCharsets.UTF_8)), "passphrase");

    private final OneToOneConcurrentArrayQueue<String> queue = new OneToOneConcurrentArrayQueue<>(64);
    private final RecordingMarketDataListener published = new RecordingMarketDataListener();
    private final Queue<OrderBookSnapshot> snapshots = new ArrayDeque<>();
    private final List<CoinbaseWebSocketClient> clients = new ArrayList<>();
    private final List<Throwable> errors = new ArrayList<>();
    private int snapshotRequests;
    private boolean engineConnected = true;
    private long now;

    private final GatewayAgent agent = new GatewayAgent(
            queue,
            new ObjectMapper(),
            Map.of("BTC-USD", new CoinbaseSynchronizer(this::nextSnapshot,
                    new CoinbaseTranslator(INSTRUMENT_ID, published))),
            () -> engineConnected,
            this::newClient,
            () -> now,
            Duration.ofSeconds(1),
            10,
            errors::add);

    @Test
    void shouldConnectOnFirstWork() {
        agent.doWork();
        agent.doWork();

        assertEquals(1, clients.size());
    }

    @Test
    void shouldTranslateQueuedMessagesAndPublishThem() {
        snapshots.add(new OrderBookSnapshot(100L, List.of(), List.of()));
        queue.offer(open(101L, "a"));

        agent.doWork();

        assertEquals(List.of(
                List.of("snapshotStart", INSTRUMENT_ID, 0L, 0L),
                List.of("snapshotEnd", INSTRUMENT_ID, 0L),
                List.of("orderAdd", INSTRUMENT_ID, 1L, 1L, Side.BID, 10_000_000_000L, 100_000_000L)),
                published.calls);
        assertTrue(errors.isEmpty());
    }

    @Test
    void shouldIgnoreSubscriptionsAndReportCoinbaseErrors() {
        queue.offer("{\"type\":\"subscriptions\",\"channels\":[{\"name\":\"full\",\"product_ids\":[\"BTC-USD\"]}]}");
        queue.offer("{\"type\":\"error\",\"message\":\"Failed to subscribe\",\"reason\":\"invalid signature\"}");

        agent.doWork();

        assertEquals(1, errors.size());
        assertEquals("Coinbase error: Failed to subscribe, reason: invalid signature", errors.get(0).getMessage());
        assertTrue(published.calls.isEmpty());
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
        assertEquals(3, published.calls.size());
    }

    @Test
    void shouldSkipThrottledSnapshotRequestsWithoutReportingErrors() {
        queue.offer(open(101L, "a"));
        queue.offer(open(102L, "b"));

        agent.doWork();

        assertEquals(2, snapshotRequests);
        assertTrue(errors.isEmpty());
        assertTrue(published.calls.isEmpty());
    }

    @Test
    void shouldDiscardMessagesWhileEngineIsDisconnectedAndResynchronizeAfterwards() {
        snapshots.add(new OrderBookSnapshot(100L, List.of(), List.of()));
        snapshots.add(new OrderBookSnapshot(110L, List.of(), List.of()));
        queue.offer(open(101L, "a"));
        agent.doWork();
        published.calls.clear();

        engineConnected = false;
        queue.offer(open(102L, "b"));
        agent.doWork();
        assertTrue(queue.isEmpty());
        assertTrue(published.calls.isEmpty());

        engineConnected = true;
        queue.offer(open(111L, "c"));
        agent.doWork();

        assertEquals(2, snapshotRequests);
        assertEquals(List.of(
                List.of("snapshotStart", INSTRUMENT_ID, 0L, 0L),
                List.of("snapshotEnd", INSTRUMENT_ID, 0L),
                List.of("orderAdd", INSTRUMENT_ID, 1L, 2L, Side.BID, 10_000_000_000L, 100_000_000L)),
                published.calls);
    }

    @Test
    void shouldReportClosureAndReconnectNoMoreOftenThanReconnectDelay() {
        agent.doWork();
        clients.get(0).onClose(null, 1006, "abnormal");

        now = SECOND / 2;
        agent.doWork();
        assertEquals(1, clients.size());

        now = SECOND;
        agent.doWork();
        assertEquals(2, clients.size());
        assertEquals(1, errors.size());
        assertEquals("Coinbase websocket closed", errors.get(0).getMessage());
    }

    private OrderBookSnapshot nextSnapshot() {
        snapshotRequests++;
        OrderBookSnapshot snapshot = snapshots.poll();
        if (snapshot == null) {
            throw new RequestThrottledException(SECOND);
        }
        return snapshot;
    }

    private CoinbaseWebSocketClient newClient() {
        CoinbaseWebSocketClient client = new CoinbaseWebSocketClient(queue, List.of("BTC-USD"), CREDENTIALS, () -> 0L);
        clients.add(client);
        return client;
    }

    private static String open(long sequence, String orderId) {
        return "{\"type\":\"open\",\"product_id\":\"BTC-USD\",\"sequence\":" + sequence + ",\"order_id\":\""
                + orderId + "\",\"side\":\"buy\",\"price\":\"100.00\",\"remaining_size\":\"1\"}";
    }
}
