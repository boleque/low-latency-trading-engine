package com.hft.gatewayin.acl.bitfinex;

import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.WebSocket;
import java.util.List;
import java.util.Objects;
import java.util.concurrent.CompletionException;
import java.util.concurrent.CompletionStage;
import java.util.concurrent.Executor;
import java.util.concurrent.atomic.AtomicBoolean;

import org.agrona.ErrorHandler;
import org.agrona.concurrent.EpochClock;
import org.agrona.concurrent.OneToOneConcurrentArrayQueue;

import com.hft.gatewayin.metrics.GatewayMetrics;

public final class BitfinexWebSocketClient implements WebSocket.Listener {

    static final long SEQUENCE_FLAG = 65536;

    private static final String CONF_MESSAGE = "{\"event\":\"conf\",\"flags\":" + SEQUENCE_FLAG + "}";
    private static final String SUBSCRIBE_MESSAGE =
            "{\"event\":\"subscribe\",\"channel\":\"book\",\"symbol\":\"%s\",\"prec\":\"R0\",\"len\":\"%d\"}";

    private final OneToOneConcurrentArrayQueue<String> queue;
    private final List<String> symbols;
    private final int bookLength;
    private final AtomicBoolean snapshotRequested;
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

    public BitfinexWebSocketClient(
            OneToOneConcurrentArrayQueue<String> queue,
            List<String> symbols,
            int bookLength,
            AtomicBoolean snapshotRequested,
            EpochClock clock,
            HttpClient httpClient,
            URI uri,
            Executor reconnectExecutor,
            ErrorHandler errorHandler,
            GatewayMetrics metrics) {
        this.queue = Objects.requireNonNull(queue, "queue");
        this.symbols = List.copyOf(symbols);
        this.bookLength = bookLength;
        this.snapshotRequested = Objects.requireNonNull(snapshotRequested, "snapshotRequested");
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
        snapshotRequested.set(false);
        webSocket.sendText(CONF_MESSAGE, true);
        for (String symbol : symbols) {
            webSocket.sendText(String.format(SUBSCRIBE_MESSAGE, symbol, bookLength), true);
        }
        webSocket.request(1);
    }

    @Override
    public CompletionStage<?> onText(WebSocket webSocket, CharSequence data, boolean last) {
        if (snapshotRequested.getAndSet(false)) {
            webSocket.sendClose(WebSocket.NORMAL_CLOSURE, "snapshot requested");
        }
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
        reconnect(new IllegalStateException("Closed by Bitfinex: " + statusCode + " " + reason));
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
        errorHandler.onError(new IllegalStateException("Bitfinex websocket closed", cause));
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
