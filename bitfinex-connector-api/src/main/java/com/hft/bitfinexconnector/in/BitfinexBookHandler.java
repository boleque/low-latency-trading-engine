package com.hft.bitfinexconnector.in;

import java.util.Collection;
import java.util.Objects;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.function.LongConsumer;

import org.agrona.DirectBuffer;
import org.agrona.collections.Long2LongHashMap;
import org.agrona.collections.Long2ObjectHashMap;

import com.hft.marketdata.MarketDataListener;
import com.hft.marketdata.sbe.Side;

public final class BitfinexBookHandler {

    private static final long NOT_TRACKING = 0;
    private static final long NULL_PRICE = Long.MIN_VALUE;

    private final Long2ObjectHashMap<InstrumentState> instrumentsById = new Long2ObjectHashMap<>();
    private final Long2ObjectHashMap<InstrumentState> instrumentsByChanId = new Long2ObjectHashMap<>();
    private final MarketDataListener listener;
    private final AtomicBoolean snapshotRequested;
    private final LongConsumer snapshotLoaded;
    private final Runnable sequenceGapDetected;
    private InstrumentState snapshotInstrument;
    private long lastSequence = NOT_TRACKING;

    public BitfinexBookHandler(
            Collection<Long> instrumentIds,
            MarketDataListener listener,
            AtomicBoolean snapshotRequested,
            LongConsumer snapshotLoaded,
            Runnable sequenceGapDetected) {
        for (long instrumentId : instrumentIds) {
            instrumentsById.put(instrumentId, new InstrumentState(instrumentId));
        }
        this.listener = Objects.requireNonNull(listener, "listener");
        this.snapshotRequested = Objects.requireNonNull(snapshotRequested, "snapshotRequested");
        this.snapshotLoaded = Objects.requireNonNull(snapshotLoaded, "snapshotLoaded");
        this.sequenceGapDetected = Objects.requireNonNull(sequenceGapDetected, "sequenceGapDetected");
    }

    public void onSubscribed(long chanId, long instrumentId) {
        InstrumentState instrument = instrumentsById.get(instrumentId);
        if (instrument == null) {
            throw new IllegalStateException("Unknown instrument: " + instrumentId);
        }

        if (instrumentsByChanId.containsValue(instrument)) {
            reset();
        }
        instrumentsByChanId.put(chanId, instrument);
    }

    public void onConf(boolean ok, long flags) {
        if (!ok || (flags & BitfinexBookCommands.SEQUENCE_FLAG) == 0) {
            throw new IllegalStateException("Bitfinex sequence numbers not enabled: ok=" + ok + ", flags=" + flags);
        }
    }

    public void onError(int code, DirectBuffer buffer, int textOffset, int textLength) {
        throw new IllegalStateException(
                "Bitfinex error: " + buffer.getStringWithoutLengthAscii(textOffset, textLength) + ", code: " + code);
    }

    public void onSnapshotStart(long chanId, long sequence, int orderCount) {
        snapshotInstrument = accept(chanId, sequence);
        if (snapshotInstrument == null) {
            return;
        }
        snapshotInstrument.pricesById.clear();
        snapshotInstrument.resetSequenceNumber();
        listener.onSnapshotStart(snapshotInstrument.instrumentId, snapshotInstrument.sequenceNumber, orderCount);
    }

    public void onSnapshotOrder(long orderId, long price, long amount) {
        if (snapshotInstrument == null) {
            return;
        }
        snapshotInstrument.pricesById.put(orderId, price);
        listener.onSnapshotOrder(snapshotInstrument.instrumentId, orderId, toSide(amount), price, Math.abs(amount));
    }

    public void onSnapshotEnd() {
        if (snapshotInstrument == null) {
            return;
        }
        listener.onSnapshotEnd(snapshotInstrument.instrumentId, snapshotInstrument.sequenceNumber);
        snapshotLoaded.accept(snapshotInstrument.instrumentId);
        snapshotInstrument = null;
    }

    public void onUpdate(long chanId, long sequence, long orderId, long price, long amount) {
        InstrumentState instrument = accept(chanId, sequence);
        if (instrument == null) {
            return;
        }

        long knownPrice = instrument.pricesById.get(orderId);

        if (price == 0) {
            if (knownPrice != NULL_PRICE) {
                instrument.pricesById.remove(orderId);
                listener.onOrderDelete(instrument.instrumentId, instrument.nextSequenceNumber(), orderId);
            }
            return;
        }

        long quantity = Math.abs(amount);
        if (knownPrice == price) {
            listener.onOrderModify(instrument.instrumentId, instrument.nextSequenceNumber(), orderId, quantity);
            return;
        }

        if (knownPrice != NULL_PRICE) {
            listener.onOrderDelete(instrument.instrumentId, instrument.nextSequenceNumber(), orderId);
        }
        instrument.pricesById.put(orderId, price);
        listener.onOrderAdd(instrument.instrumentId, instrument.nextSequenceNumber(), orderId, toSide(amount),
                price, quantity);
    }

    public void onHeartbeat(long chanId, long sequence) {
        accept(chanId, sequence);
    }

    public void resynchronize() {
        reset();
        snapshotRequested.set(true);
    }

    public void reset() {
        instrumentsByChanId.clear();
        lastSequence = NOT_TRACKING;
        snapshotInstrument = null;
    }

    private InstrumentState accept(long chanId, long sequence) {
        InstrumentState instrument = instrumentsByChanId.get(chanId);
        if (instrument == null) {
            return null;
        }

        if (lastSequence != NOT_TRACKING && sequence != lastSequence + 1) {
            sequenceGapDetected.run();
            resynchronize();
            return null;
        }

        lastSequence = sequence;
        return instrument;
    }

    private static Side toSide(long amount) {
        return amount > 0 ? Side.BID : Side.ASK;
    }

    private static final class InstrumentState {

        private final long instrumentId;
        private final Long2LongHashMap pricesById = new Long2LongHashMap(NULL_PRICE);
        private long sequenceNumber;

        private InstrumentState(long instrumentId) {
            this.instrumentId = instrumentId;
        }

        private long nextSequenceNumber() {
            sequenceNumber++;
            return sequenceNumber;
        }

        private void resetSequenceNumber() {
            sequenceNumber = 0;
        }
    }
}
