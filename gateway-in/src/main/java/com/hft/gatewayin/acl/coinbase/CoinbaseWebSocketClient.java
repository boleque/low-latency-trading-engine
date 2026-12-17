package com.hft.gatewayin.acl.coinbase;

import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.WebSocket;
import java.util.List;
import java.util.Objects;
import java.util.concurrent.CompletionException;
import java.util.concurrent.CompletionStage;
import java.util.concurrent.Executor;

import org.agrona.ErrorHandler;
import org.agrona.concurrent.EpochClock;
import org.agrona.concurrent.OneToOneConcurrentArrayQueue;

import com.hft.gatewayin.metrics.GatewayMetrics;

public final class CoinbaseWebSocketClient implements WebSocket.Listener {

    private final OneToOneConcurrentArrayQueue<String> queue;
    private final List<String> productIds;
    private final CoinbaseCredentials credentials;
    private final EpochClock clock;
    private final HttpClient httpClient;
    private final URI uri;
    private final Executor reconnectExecutor;
    private final ErrorHandler errorHandler;
    private final StringBuilder fragments = new StringBuilder();
    private final GatewayMetrics metrics;
    private volatile WebSocket webSocket;
    private volatile boolean stopped;
    private volatile long lastMessageTime;

    public CoinbaseWebSocketClient(
            OneToOneConcurrentArrayQueue<String> queue,
            List<String> productIds,
            CoinbaseCredentials credentials,
            EpochClock clock,
            HttpClient httpClient,
            URI uri,
            Executor reconnectExecutor,
            ErrorHandler errorHandler,
            GatewayMetrics metrics) {
        this.queue = Objects.requireNonNull(queue, "queue");
        this.productIds = List.copyOf(productIds);
        this.credentials = Objects.requireNonNull(credentials, "credentials");
        this.clock = Objects.requireNonNull(clock, "clock");
        this.httpClient = Objects.requireNonNull(httpClient, "httpClient");
        this.uri = Objects.requireNonNull(uri, "uri");
        this.reconnectExecutor = Objects.requireNonNull(reconnectExecutor, "reconnectExecutor");
        this.errorHandler = Objects.requireNonNull(errorHandler, "errorHandler");
        this.lastMessageTime = clock.time();
        this.metrics = Objects.requireNonNull(metrics, "metrics");
        metrics.monitorWebSocket(this::isConnected, this::idleSeconds);
    }

    public void start() {
        lastMessageTime = clock.time();
        connect();
    }

    public void stop() {
        stopped = true;
        WebSocket current = webSocket;
        if (current != null) {
            current.abort();
        }
    }

    @Override
    public void onOpen(WebSocket webSocket) {
        this.webSocket = webSocket;
        if (stopped) {
            webSocket.abort();
            return;
        }
        fragments.setLength(0);
        webSocket.sendText(CoinbaseSubscribeMessage.create(productIds, credentials, clock.time() / 1000), true);
        webSocket.request(1);
    }

    @Override
    public CompletionStage<?> onText(WebSocket webSocket, CharSequence data, boolean last) {
        fragments.append(data);
        if (last) {
            lastMessageTime = clock.time();
            if (!queue.offer(fragments.toString())) {
                metrics.messageDropped();
            }
            fragments.setLength(0);
        }
        webSocket.request(1);
        return null;
    }

    @Override
    public CompletionStage<?> onClose(WebSocket webSocket, int statusCode, String reason) {
        reconnect(new IllegalStateException("Closed by Coinbase: " + statusCode + " " + reason));
        return null;
    }

    @Override
    public void onError(WebSocket webSocket, Throwable error) {
        reconnect(error);
    }

    public boolean isConnected() {
        return webSocket != null && !stopped;
    }

    private void connect() {
        httpClient.newWebSocketBuilder().buildAsync(uri, this)
                .whenComplete((ignored, failure) -> {
                    if (failure != null) {
                        reconnect(failure instanceof CompletionException && failure.getCause() != null
                                ? failure.getCause()
                                : failure);
                    }
                });
    }

    private void reconnect(Throwable cause) {
        webSocket = null;
        if (stopped) {
            return;
        }
        errorHandler.onError(new IllegalStateException("Coinbase websocket closed", cause));
        reconnectExecutor.execute(this::reconnectIfRunning);
    }

    private double idleSeconds() {
        return (clock.time() - lastMessageTime) / 1000.0;
    }

    private void reconnectIfRunning() {
        if (!stopped) {
            connect();
        }
    }
}
