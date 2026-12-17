package com.hft.gatewayin.acl.coinbase;

import java.io.IOException;
import java.net.http.WebSocket;
import java.nio.ByteBuffer;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Base64;
import java.util.List;
import java.util.concurrent.CompletableFuture;

import org.agrona.concurrent.OneToOneConcurrentArrayQueue;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

public class CoinbaseWebSocketClientTest {

    private static final CoinbaseCredentials CREDENTIALS = new CoinbaseCredentials(
            "test-key", Base64.getEncoder().encodeToString("test-secret".getBytes(StandardCharsets.UTF_8)), "test-passphrase");

    private final OneToOneConcurrentArrayQueue<String> queue = new OneToOneConcurrentArrayQueue<>(2);
    private final CoinbaseWebSocketClient client = new CoinbaseWebSocketClient(
            queue, List.of("BTC-USD"), CREDENTIALS, () -> 1_700_000_000_123L);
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
    void shouldMarkClosedWhenConnectionCannotBeOpened() {
        Throwable failure = assertThrows(Exception.class, () -> client.connect(
                java.net.http.HttpClient.newHttpClient(), java.net.URI.create("ws://localhost:1")).join());

        assertTrue(client.isClosed());
        assertSame(failure.getCause(), client.error());
    }

    @Test
    void shouldMarkClosedOnClose() {
        assertFalse(client.isClosed());

        client.onClose(webSocket, WebSocket.NORMAL_CLOSURE, "bye");

        assertTrue(client.isClosed());
    }

    @Test
    void shouldMarkClosedAndKeepErrorOnError() {
        IOException error = new IOException("connection reset");

        client.onError(webSocket, error);

        assertTrue(client.isClosed());
        assertSame(error, client.error());
    }

    private static final class RecordingWebSocket implements WebSocket {

        private final List<String> sentTexts = new ArrayList<>();
        private long requested;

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
        }
    }
}
