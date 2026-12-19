package com.hft.gatewayin;

import java.util.Objects;
import java.util.function.BooleanSupplier;

import org.agrona.ErrorHandler;
import org.agrona.MutableDirectBuffer;
import org.agrona.concurrent.Agent;
import org.agrona.concurrent.MessageHandler;
import org.agrona.concurrent.ringbuffer.RingBuffer;

import com.hft.bitfinexconnector.BitfinexRecordType;
import com.hft.bitfinexconnector.marketdata.BitfinexBookParser;
import com.hft.bitfinexconnector.marketdata.BitfinexSynchronizer;
import com.hft.gatewayin.metrics.GatewayMetrics;

public final class GatewayAgent implements Agent {

    private final RingBuffer ringBuffer;
    private final BitfinexBookParser parser;
    private final BitfinexSynchronizer synchronizer;
    private final BooleanSupplier engineConnected;
    private final int drainLimit;
    private final ErrorHandler errorHandler;
    private final MessageHandler processor = this::process;
    private final MessageHandler discarder = (recordType, buffer, index, length) -> { };
    private boolean resynchronizationPending;

    public GatewayAgent(
            RingBuffer ringBuffer,
            BitfinexBookParser parser,
            BitfinexSynchronizer synchronizer,
            BooleanSupplier engineConnected,
            int drainLimit,
            ErrorHandler errorHandler,
            GatewayMetrics metrics) {
        this.ringBuffer = Objects.requireNonNull(ringBuffer, "ringBuffer");
        this.parser = Objects.requireNonNull(parser, "parser");
        this.synchronizer = Objects.requireNonNull(synchronizer, "synchronizer");
        this.engineConnected = Objects.requireNonNull(engineConnected, "engineConnected");
        if (drainLimit <= 0) {
            throw new IllegalArgumentException("drainLimit must be positive: " + drainLimit);
        }
        this.drainLimit = drainLimit;
        this.errorHandler = Objects.requireNonNull(errorHandler, "errorHandler");
        metrics.monitorRingBuffer(ringBuffer);
        metrics.monitorEngineConnection(engineConnected);
    }

    @Override
    public int doWork() {
        // engine is not connected: nothing can be published, so queued events are discarded
        // a fresh snapshot is requested once the engine connects, so the book is rebuilt
        // from a state that already includes the discarded events.
        if (!engineConnected.getAsBoolean()) {
            resynchronizationPending = true;
            return ringBuffer.read(discarder);
        }

        if (resynchronizationPending) {
            synchronizer.resynchronize();
            resynchronizationPending = false;
        }ч
        return ringBuffer.read(processor, drainLimit);
    }

    @Override
    public String roleName() {
        return "gateway-in";
    }

    private void process(int recordType, MutableDirectBuffer buffer, int index, int length) {
        try {
            switch (recordType) {
                case BitfinexRecordType.MESSAGE -> parser.parse(buffer, index, length);
                case BitfinexRecordType.DISCONNECTED -> synchronizer.reset();
                default -> { }
            }
        } catch (Exception e) {
            errorHandler.onError(e);
        }
    }
}
