package com.hft.bitfinexconnector.marketdata;

import java.util.Map;
import java.util.Objects;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.function.LongConsumer;

import org.agrona.DirectBuffer;
import org.agrona.collections.Long2ObjectHashMap;

public final class BitfinexSynchronizer implements BitfinexBookListener {

    private static final long NOT_TRACKING = 0;

    private final Long2ObjectHashMap<BitfinexTranslator> translatorsByInstrumentId = new Long2ObjectHashMap<>();
    private final AtomicBoolean snapshotRequested;
    private final LongConsumer snapshotLoaded;
    private final Long2ObjectHashMap<BitfinexTranslator> translatorsByChanId = new Long2ObjectHashMap<>();
    private BitfinexTranslator snapshotTranslator;
    private long lastSequence = NOT_TRACKING;

    public BitfinexSynchronizer(
            Map<Long, BitfinexTranslator> translatorsByInstrumentId,
            AtomicBoolean snapshotRequested,
            LongConsumer snapshotLoaded) {
        this.translatorsByInstrumentId.putAll(translatorsByInstrumentId);
        this.snapshotRequested = Objects.requireNonNull(snapshotRequested, "snapshotRequested");
        this.snapshotLoaded = Objects.requireNonNull(snapshotLoaded, "snapshotLoaded");
    }

    @Override
    public void onSubscribed(long chanId, long instrumentId) {
        BitfinexTranslator translator = translatorsByInstrumentId.get(instrumentId);
        if (translator == null) {
            throw new IllegalStateException("Unknown instrument: " + instrumentId);
        }

        if (translatorsByChanId.containsValue(translator)) {
            reset();
        }
        translatorsByChanId.put(chanId, translator);
    }

    @Override
    public void onConf(boolean ok, long flags) {
        if (!ok || (flags & BitfinexBookCommands.SEQUENCE_FLAG) == 0) {
            throw new IllegalStateException("Bitfinex sequence numbers not enabled: ok=" + ok + ", flags=" + flags);
        }
    }

    @Override
    public void onError(int code, DirectBuffer buffer, int textOffset, int textLength) {
        throw new IllegalStateException(
                "Bitfinex error: " + buffer.getStringWithoutLengthAscii(textOffset, textLength) + ", code: " + code);
    }

    @Override
    public void onSnapshotStart(long chanId, long sequence, int orderCount) {
        snapshotTranslator = accept(chanId, sequence);
        if (snapshotTranslator != null) {
            snapshotTranslator.onSnapshotStart(orderCount);
        }
    }

    @Override
    public void onSnapshotOrder(long orderId, long price, long amount) {
        if (snapshotTranslator != null) {
            snapshotTranslator.onSnapshotOrder(orderId, price, amount);
        }
    }

    @Override
    public void onSnapshotEnd() {
        if (snapshotTranslator != null) {
            snapshotTranslator.onSnapshotEnd();
            snapshotLoaded.accept(snapshotTranslator.instrumentId());
            snapshotTranslator = null;
        }
    }

    @Override
    public void onUpdate(long chanId, long sequence, long orderId, long price, long amount) {
        BitfinexTranslator translator = accept(chanId, sequence);
        if (translator != null) {
            translator.onUpdate(orderId, price, amount);
        }
    }

    @Override
    public void onHeartbeat(long chanId, long sequence) {
        accept(chanId, sequence);
    }

    public void resynchronize() {
        reset();
        snapshotRequested.set(true);
    }

    public void reset() {
        translatorsByChanId.clear();
        lastSequence = NOT_TRACKING;
        snapshotTranslator = null;
    }

    private BitfinexTranslator accept(long chanId, long sequence) {
        BitfinexTranslator translator = translatorsByChanId.get(chanId);
        if (translator == null) {
            return null;
        }

        if (lastSequence != NOT_TRACKING && sequence != lastSequence + 1) {
            resynchronize();
            return null;
        }

        lastSequence = sequence;
        return translator;
    }
}
