package com.hft.gatewayin;

import java.time.Duration;
import java.util.Map;
import java.util.Objects;
import java.util.function.BooleanSupplier;
import java.util.function.Consumer;
import java.util.function.Supplier;

import org.agrona.ErrorHandler;
import org.agrona.concurrent.Agent;
import org.agrona.concurrent.NanoClock;
import org.agrona.concurrent.OneToOneConcurrentArrayQueue;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.hft.gatewayin.acl.coinbase.CoinbaseMessage;
import com.hft.gatewayin.acl.coinbase.CoinbaseSynchronizer;
import com.hft.gatewayin.acl.coinbase.CoinbaseWebSocketClient;
import com.hft.gatewayin.acl.coinbase.RequestThrottledException;

public final class GatewayAgent implements Agent {

    private final OneToOneConcurrentArrayQueue<String> queue;
    private final ObjectMapper objectMapper;
    private final Map<String, CoinbaseSynchronizer> synchronizersByProductId;
    private final BooleanSupplier engineConnected;
    private final Supplier<CoinbaseWebSocketClient> connector;
    private final NanoClock clock;
    private final long reconnectDelayNanos;
    private final int drainLimit;
    private final ErrorHandler errorHandler;
    private final Consumer<String> processor = this::process;
    private final Consumer<String> discarder = json -> { };
    private CoinbaseWebSocketClient client;
    private long nextConnectNanos = Long.MIN_VALUE;
    private boolean resynchronizationPending;

    public GatewayAgent(
            OneToOneConcurrentArrayQueue<String> queue,
            ObjectMapper objectMapper,
            Map<String, CoinbaseSynchronizer> synchronizersByProductId,
            BooleanSupplier engineConnected,
            Supplier<CoinbaseWebSocketClient> connector,
            NanoClock clock,
            Duration reconnectDelay,
            int drainLimit,
            ErrorHandler errorHandler) {
        this.queue = Objects.requireNonNull(queue, "queue");
        this.objectMapper = Objects.requireNonNull(objectMapper, "objectMapper");
        this.synchronizersByProductId = Map.copyOf(synchronizersByProductId);
        this.engineConnected = Objects.requireNonNull(engineConnected, "engineConnected");
        this.connector = Objects.requireNonNull(connector, "connector");
        this.clock = Objects.requireNonNull(clock, "clock");
        this.reconnectDelayNanos = reconnectDelay.toNanos();
        if (drainLimit <= 0) {
            throw new IllegalArgumentException("drainLimit must be positive: " + drainLimit);
        }
        this.drainLimit = drainLimit;
        this.errorHandler = Objects.requireNonNull(errorHandler, "errorHandler");
    }

    @Override
    public int doWork() {
        int workCount = connectIfClosed();

        // engine is not connected: nothing can be published, so queued events are discarded
        // synchronizers are switched to SYNCING once per disconnection, so the first event
        // after the engine connects loads a fresh snapshot that already includes the discarded events.
        if (!engineConnected.getAsBoolean()) {
            if (!resynchronizationPending) {
                synchronizersByProductId.values().forEach(CoinbaseSynchronizer::resynchronize);
                resynchronizationPending = true;
            }
            return workCount + queue.drain(discarder);
        }

        resynchronizationPending = false;
        return workCount + queue.drain(processor, drainLimit);
    }

    @Override
    public String roleName() {
        return "gateway-in";
    }

    private int connectIfClosed() {
        if (client != null && !client.isClosed()) {
            return 0;
        }
        long now = clock.nanoTime();
        if (now < nextConnectNanos) {
            return 0;
        }
        if (client != null) {
            errorHandler.onError(new IllegalStateException("Coinbase websocket closed", client.error()));
        }
        nextConnectNanos = now + reconnectDelayNanos;
        client = connector.get();
        return 1;
    }

    private void process(String json) {
        try {
            JsonNode node = objectMapper.readTree(json);
            String type = node.path("type").asText();
            switch (type) {
                case "subscriptions" -> { }
                case "error" -> errorHandler.onError(new IllegalStateException(
                        "Coinbase error: " + node.path("message").asText() + ", reason: " + node.path("reason").asText()));
                default -> dispatch(objectMapper.treeToValue(node, CoinbaseMessage.class));
            }
        } catch (RequestThrottledException ignored) {
        } catch (Exception e) {
            errorHandler.onError(e);
        }
    }

    private void dispatch(CoinbaseMessage message) {
        CoinbaseSynchronizer synchronizer = synchronizersByProductId.get(message.productId());
        if (synchronizer == null) {
            errorHandler.onError(new IllegalStateException("Unknown Coinbase product: " + message.productId()));
            return;
        }
        synchronizer.onMessage(message);
    }
}
