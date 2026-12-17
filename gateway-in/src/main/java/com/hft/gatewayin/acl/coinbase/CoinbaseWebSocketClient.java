package com.hft.gatewayin.acl.coinbase;

import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.WebSocket;
import java.util.List;
import java.util.Objects;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CompletionException;
import java.util.concurrent.CompletionStage;
import java.util.concurrent.atomic.AtomicLong;

import org.agrona.concurrent.EpochClock;
import org.agrona.concurrent.OneToOneConcurrentArrayQueue;

public final class CoinbaseWebSocketClient implements WebSocket.Listener {

    private final OneToOneConcurrentArrayQueue<String> queue;
    private final List<String> productIds;
    private final CoinbaseCredentials credentials;
    private final EpochClock clock;
    private final StringBuilder fragments = new StringBuilder();
    private final AtomicLong droppedMessages = new AtomicLong();
    private volatile boolean closed;
    private volatile Throwable error;

    public CoinbaseWebSocketClient(
            OneToOneConcurrentArrayQueue<String> queue,
            List<String> productIds,
            CoinbaseCredentials credentials,
            EpochClock clock) {
        this.queue = Objects.requireNonNull(queue, "queue");
        this.productIds = List.copyOf(productIds);
        this.credentials = Objects.requireNonNull(credentials, "credentials");
        this.clock = Objects.requireNonNull(clock, "clock");
    }

    public CompletableFuture<WebSocket> connect(HttpClient httpClient, URI uri) {
        return httpClient.newWebSocketBuilder().buildAsync(uri, this)
                .whenComplete((webSocket, failure) -> {
                    if (failure != null) {
                        error = failure instanceof CompletionException && failure.getCause() != null
                                ? failure.getCause()
                                : failure;
                        closed = true;
                    }
                });
    }

    @Override
    public void onOpen(WebSocket webSocket) {
        webSocket.sendText(CoinbaseSubscribeMessage.create(productIds, credentials, clock.time() / 1000), true);
        webSocket.request(1);
    }

    @Override
    public CompletionStage<?> onText(WebSocket webSocket, CharSequence data, boolean last) {
        fragments.append(data);
        if (last) {
            if (!queue.offer(fragments.toString())) {
                droppedMessages.incrementAndGet();
            }
            fragments.setLength(0);
        }
        webSocket.request(1);
        return null;
    }

    @Override
    public CompletionStage<?> onClose(WebSocket webSocket, int statusCode, String reason) {
        closed = true;
        return null;
    }

    @Override
    public void onError(WebSocket webSocket, Throwable error) {
        this.error = error;
        closed = true;
    }

    public boolean isClosed() {
        return closed;
    }

    public Throwable error() {
        return error;
    }

    public long droppedMessages() {
        return droppedMessages.get();
    }
}
