package com.hft.gatewayin.acl.bitfinex;

import java.util.Map;
import java.util.Objects;
import java.util.concurrent.atomic.AtomicBoolean;

import org.agrona.collections.Long2ObjectHashMap;

public final class BitfinexSynchronizer {

    private static final long NOT_TRACKING = 0;

    private final Map<String, BitfinexTranslator> translatorsBySymbol;
    private final AtomicBoolean snapshotRequested;
    private final Long2ObjectHashMap<BitfinexTranslator> translatorsByChanId = new Long2ObjectHashMap<>();
    private long lastSequence = NOT_TRACKING;

    public BitfinexSynchronizer(Map<String, BitfinexTranslator> translatorsBySymbol, AtomicBoolean snapshotRequested) {
        this.translatorsBySymbol = Map.copyOf(translatorsBySymbol);
        this.snapshotRequested = Objects.requireNonNull(snapshotRequested, "snapshotRequested");
    }

    public void onMessage(BitfinexMessage message) {
        switch (message) {
            case SubscribedEvent subscribed -> onSubscribed(subscribed);
            case BookSnapshot snapshot -> {
                BitfinexTranslator translator = accept(snapshot.chanId(), snapshot.sequence());
                if (translator != null) {
                    translator.onSnapshot(snapshot.orders());
                }
            }
            case BookUpdate update -> {
                BitfinexTranslator translator = accept(update.chanId(), update.sequence());
                if (translator != null) {
                    translator.onUpdate(update.order());
                }
            }
            case Heartbeat heartbeat -> accept(heartbeat.chanId(), heartbeat.sequence());
            case ErrorEvent error -> { }
            case OtherEvent other -> { }
        }
    }

    public void resynchronize() {
        translatorsByChanId.clear();
        lastSequence = NOT_TRACKING;
        snapshotRequested.set(true);
    }

    private void onSubscribed(SubscribedEvent subscribed) {
        BitfinexTranslator translator = translatorsBySymbol.get(subscribed.symbol());
        if (translator == null) {
            throw new IllegalStateException("Unknown Bitfinex symbol: " + subscribed.symbol());
        }

        if (translatorsByChanId.containsValue(translator)) {
            translatorsByChanId.clear();
            lastSequence = NOT_TRACKING;
        }
        translatorsByChanId.put(subscribed.chanId(), translator);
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
