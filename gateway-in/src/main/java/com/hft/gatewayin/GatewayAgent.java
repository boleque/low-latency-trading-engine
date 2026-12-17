package com.hft.gatewayin;

import java.util.Objects;
import java.util.function.BooleanSupplier;
import java.util.function.Consumer;

import org.agrona.ErrorHandler;
import org.agrona.concurrent.Agent;
import org.agrona.concurrent.OneToOneConcurrentArrayQueue;

import com.hft.gatewayin.acl.bitfinex.BitfinexMessage;
import com.hft.gatewayin.acl.bitfinex.BitfinexParser;
import com.hft.gatewayin.acl.bitfinex.BitfinexSynchronizer;
import com.hft.gatewayin.acl.bitfinex.ErrorEvent;
import com.hft.gatewayin.metrics.GatewayMetrics;

public final class GatewayAgent implements Agent {

    private final OneToOneConcurrentArrayQueue<String> queue;
    private final BitfinexParser parser;
    private final BitfinexSynchronizer synchronizer;
    private final BooleanSupplier engineConnected;
    private final int drainLimit;
    private final ErrorHandler errorHandler;
    private final Consumer<String> processor = this::process;
    private final Consumer<String> discarder = json -> { };
    private boolean resynchronizationPending;

    public GatewayAgent(
            OneToOneConcurrentArrayQueue<String> queue,
            BitfinexParser parser,
            BitfinexSynchronizer synchronizer,
            BooleanSupplier engineConnected,
            int drainLimit,
            ErrorHandler errorHandler,
            GatewayMetrics metrics) {
        this.queue = Objects.requireNonNull(queue, "queue");
        this.parser = Objects.requireNonNull(parser, "parser");
        this.synchronizer = Objects.requireNonNull(synchronizer, "synchronizer");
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
        // a fresh snapshot is requested once the engine connects, so the book is rebuilt
        // from a state that already includes the discarded events.
        if (!engineConnected.getAsBoolean()) {
            resynchronizationPending = true;
            return queue.drain(discarder);
        }

        if (resynchronizationPending) {
            synchronizer.resynchronize();
            resynchronizationPending = false;
        }
        return queue.drain(processor, drainLimit);
    }

    @Override
    public String roleName() {
        return "gateway-in";
    }

    private void process(String json) {
        try {
            BitfinexMessage message = parser.parse(json);
            if (message instanceof ErrorEvent error) {
                errorHandler.onError(new IllegalStateException(
                        "Bitfinex error: " + error.message() + ", code: " + error.code()));
                return;
            }
            synchronizer.onMessage(message);
        } catch (Exception e) {
            errorHandler.onError(e);
        }
    }
}
