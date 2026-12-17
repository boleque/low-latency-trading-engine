package com.hft.gatewayin.acl.coinbase;

import java.io.IOException;
import java.net.ConnectException;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.WebSocket;
import java.nio.ByteBuffer;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Base64;
import java.util.List;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.TimeUnit;

import org.agrona.concurrent.OneToOneConcurrentArrayQueue;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.junit.jupiter.api.Assertions.fail;

public class CoinbaseWebSocketClientTest {

    private static final CoinbaseCredentials CREDENTIALS = new CoinbaseCredentials(
            "test-key", Base64.getEncoder().encodeToString("test-secret".getBytes(StandardCharsets.UTF_8)), "test-passphrase");
    private static final long TIMEOUT_NS = TimeUnit.SECONDS.toNanos(5);

    private final OneToOneConcurrentArrayQueue<String> queue = new OneToOneConcurrentArrayQueue<>(2);
    private final List<Runnable> reconnects = new CopyOnWriteArrayList<>();
    private final List<Throwable> errors = new CopyOnWriteArrayList<>();
    private final CoinbaseWebSocketClient client = new CoinbaseWebSocketClient(
            queue,
            List.of("BTC-USD"),
            CREDENTIALS,
            () -> 1_700_000_000_123L,
            HttpClient.newHttpClient(),
            URI.create("ws://localhost:1"),
            reconnects::add,
            errors::add);
    private final RecordingWebSocket webSocket = new RecordingWebSocket();

    @Test
    void shouldSubscribeAndRequestFirstMessageOnOpen() {
        client.onOpen(webSocket);

        assertEquals(List.of(CoinbaseSubscribeMessage.create(List.of("BTC-USD"), CREDENTIALS, 1_700_000_000L)),
                webSocket.sentTexts);
        assertEquals(1, webSocket.requested);
    }

    @Test
    void shouldAssembleFragmentsIntoOneQueuedMessage() {
        client.onText(webSocket, "{\"type\":", false);
        client.onText(webSocket, "\"open\",", false);
        assertTrue(queue.isEmpty());

        client.onText(webSocket, "\"sequence\":1}", true);
        client.onText(webSocket, "{\"type\":\"done\"}", true);

        assertEquals("{\"type\":\"open\",\"sequence\":1}", queue.poll());
        assertEquals("{\"type\":\"done\"}", queue.poll());
        assertEquals(4, webSocket.requested);
    }

    @Test
    void shouldDropIncompleteFragmentsOfPreviousConnectionOnOpen() {
        client.onText(webSocket, "{\"type\":", false);

        client.onOpen(webSocket);
        client.onText(webSocket, "{\"type\":\"done\"}", true);

        assertEquals("{\"type\":\"done\"}", queue.poll());
    }

    @Test
    void shouldCountDroppedMessagesWhenQueueIsFull() {
        client.onText(webSocket, "first", true);
        client.onText(webSocket, "second", true);
        client.onText(webSocket, "third", true);

        assertEquals(1, client.droppedMessages());
        assertEquals("first", queue.poll());
        assertEquals("second", queue.poll());
        assertEquals(3, webSocket.requested);
    }

    @Test
    void shouldReportClosureAndScheduleReconnectOnClose() {
        client.onClose(webSocket, 1006, "abnormal");

        assertEquals(1, errors.size());
        assertEquals("Closed by Coinbase: 1006 abnormal", errors.get(0).getCause().getMessage());
        assertEquals(1, reconnects.size());
    }

    @Test
    void shouldReportErrorAndScheduleReconnectOnError() {
        IOException error = new IOException("connection reset");

        client.onError(webSocket, error);

        assertEquals(1, errors.size());
        assertSame(error, errors.get(0).getCause());
        assertEquals(1, reconnects.size());
    }

    @Test
    void shouldScheduleReconnectWhenConnectionCannotBeOpenedAndReconnectWhenItRuns() {
        client.start();
        awaitReconnects(1);
        assertInstanceOf(ConnectException.class, errors.get(0).getCause());

        reconnects.get(0).run();
        awaitReconnects(2);

        assertEquals(2, errors.size());
    }

    @Test
    void shouldAbortOpenWebSocketOnStop() {
        client.onOpen(webSocket);

        client.stop();

        assertTrue(webSocket.aborted);
    }

    @Test
    void shouldNotReconnectAfterStop() {
        client.stop();

        client.onClose(webSocket, 1006, "abnormal");
        client.onError(webSocket, new IOException("connection reset"));

        assertTrue(errors.isEmpty());
        assertTrue(reconnects.isEmpty());
    }

    @Test
    void shouldAbortWebSocketOpenedAfterStop() {
        client.stop();

        client.onOpen(webSocket);

        assertTrue(webSocket.aborted);
        assertTrue(webSocket.sentTexts.isEmpty());
    }

    private void awaitReconnects(int count) {
        long deadline = System.nanoTime() + TIMEOUT_NS;
        while (reconnects.size() < count) {
            if (System.nanoTime() > deadline) {
                fail("Reconnect was not scheduled");
            }
            Thread.onSpinWait();
        }
    }

    private static final class RecordingWebSocket implements WebSocket {

        private final List<String> sentTexts = new ArrayList<>();
        private long requested;
        private boolean aborted;

        @Override
        public CompletableFuture<WebSocket> sendText(CharSequence data, boolean last) {
            sentTexts.add(data.toString());
            return CompletableFuture.completedFuture(this);
        }

        @Override
        public void request(long n) {
            requested += n;
        }

        @Override
        public CompletableFuture<WebSocket> sendBinary(ByteBuffer data, boolean last) {
            return CompletableFuture.completedFuture(this);
        }

        @Override
        public CompletableFuture<WebSocket> sendPing(ByteBuffer message) {
            return CompletableFuture.completedFuture(this);
        }

        @Override
        public CompletableFuture<WebSocket> sendPong(ByteBuffer message) {
            return CompletableFuture.completedFuture(this);
        }

        @Override
        public CompletableFuture<WebSocket> sendClose(int statusCode, String reason) {
            return CompletableFuture.completedFuture(this);
        }

        @Override
        public String getSubprotocol() {
            return "";
        }

        @Override
        public boolean isOutputClosed() {
            return false;
        }

        @Override
        public boolean isInputClosed() {
            return false;
        }

        @Override
        public void abort() {
            aborted = true;
        }
    }
}
