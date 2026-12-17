package com.hft.gatewayin;

import java.util.Map;
import java.util.Objects;
import java.util.function.BooleanSupplier;
import java.util.function.Consumer;

import org.agrona.ErrorHandler;
import org.agrona.concurrent.Agent;
import org.agrona.concurrent.OneToOneConcurrentArrayQueue;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.hft.gatewayin.acl.coinbase.CoinbaseMessage;
import com.hft.gatewayin.acl.coinbase.CoinbaseSynchronizer;
import com.hft.gatewayin.acl.coinbase.RequestThrottledException;
import com.hft.gatewayin.metrics.GatewayMetrics;

public final class GatewayAgent implements Agent {

    private final OneToOneConcurrentArrayQueue<String> queue;
    private final ObjectMapper objectMapper;
    private final Map<String, CoinbaseSynchronizer> synchronizersByProductId;
    private final BooleanSupplier engineConnected;
    private final int drainLimit;
    private final ErrorHandler errorHandler;
    private final Consumer<String> processor = this::process;
    private final Consumer<String> discarder = json -> { };
    private boolean resynchronizationPending;

    public GatewayAgent(
            OneToOneConcurrentArrayQueue<String> queue,
            ObjectMapper objectMapper,
            Map<String, CoinbaseSynchronizer> synchronizersByProductId,
            BooleanSupplier engineConnected,
            int drainLimit,
            ErrorHandler errorHandler,
            GatewayMetrics metrics) {
        this.queue = Objects.requireNonNull(queue, "queue");
        this.objectMapper = Objects.requireNonNull(objectMapper, "objectMapper");
        this.synchronizersByProductId = Map.copyOf(synchronizersByProductId);
        this.engineConnected = Objects.requireNonNull(engineConnected, "engineConnected");
        if (drainLimit <= 0) {
            throw new IllegalArgumentException("drainLimit must be positive: " + drainLimit);
        }
        this.drainLimit = drainLimit;
        this.errorHandler = Objects.requireNonNull(errorHandler, "errorHandler");
        metrics.monitorQueue(queue);
        metrics.monitorEngineConnection(engineConnected);
    }

    @Override
    public int doWork() {
        // engine is not connected: nothing can be published, so queued events are discarded
        // synchronizers are switched to SYNCING once per disconnection, so the first event
        // after the engine connects loads a fresh snapshot that already includes the discarded events.
        if (!engineConnected.getAsBoolean()) {
            if (!resynchronizationPending) {
                synchronizersByProductId.values().forEach(CoinbaseSynchronizer::resynchronize);
                resynchronizationPending = true;
            }
            return queue.drain(discarder);
        }

        resynchronizationPending = false;
        return queue.drain(processor, drainLimit);
    }

    @Override
    public String roleName() {
        return "gateway-in";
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
