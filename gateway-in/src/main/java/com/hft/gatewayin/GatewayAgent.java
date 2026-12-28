package com.hft.gatewayin;

import java.util.Objects;
import java.util.function.BooleanSupplier;

import org.agrona.ErrorHandler;
import org.agrona.MutableDirectBuffer;
import org.agrona.concurrent.Agent;
import org.agrona.concurrent.MessageHandler;
import org.agrona.concurrent.ringbuffer.RingBuffer;

import com.hft.bitfinexconnector.BitfinexRecordType;
import com.hft.bitfinexconnector.in.BitfinexBookHandler;
import com.hft.bitfinexconnector.in.BitfinexBookParser;
import com.hft.gatewayin.metrics.GatewayMetrics;

public final class GatewayAgent implements Agent {

    private final RingBuffer ringBuffer;
    private final BitfinexBookParser parser;
    private final BitfinexBookHandler bookHandler;
    private final BooleanSupplier engineConnected;
    private final int drainLimit;
    private final ErrorHandler errorHandler;
    private final MessageHandler processor = this::process;
    private final MessageHandler discarder = (recordType, buffer, index, length) -> { };
    private boolean resynchronizationPending;

    public GatewayAgent(
            RingBuffer ringBuffer,
            BitfinexBookParser parser,
            BitfinexBookHandler bookHandler,
            BooleanSupplier engineConnected,
            int drainLimit,
            ErrorHandler errorHandler,
            GatewayMetrics metrics) {
        this.ringBuffer = Objects.requireNonNull(ringBuffer, "ringBuffer");
        this.parser = Objects.requireNonNull(parser, "parser");
        this.bookHandler = Objects.requireNonNull(bookHandler, "bookHandler");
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
            int discarded = ringBuffer.read(discarder);
            if (discarded > 0) {
                resynchronizationPending = true;
            }
            return discarded;
        }

        if (resynchronizationPending) {
            bookHandler.resynchronize();
            resynchronizationPending = false;
        }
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
                case BitfinexRecordType.DISCONNECTED -> bookHandler.reset();
                default -> { }
            }
        } catch (Exception e) {
            errorHandler.onError(e);
        }
    }
}
