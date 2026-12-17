package com.hft.gatewayin.acl.bitfinex;

import java.util.Map;
import java.util.Objects;
import java.util.concurrent.atomic.AtomicBoolean;

import org.agrona.collections.Long2ObjectHashMap;

import com.hft.gatewayin.metrics.GatewayMetrics;

public final class BitfinexSynchronizer {

    private static final long NOT_TRACKING = 0;
    private static final String CONF_OK = "OK";

    private final Map<String, BitfinexTranslator> translatorsBySymbol;
    private final AtomicBoolean snapshotRequested;
    private final GatewayMetrics metrics;
    private final Long2ObjectHashMap<String> symbolsByChanId = new Long2ObjectHashMap<>();
    private long lastSequence = NOT_TRACKING;

    public BitfinexSynchronizer(
            Map<String, BitfinexTranslator> translatorsBySymbol,
            AtomicBoolean snapshotRequested,
            GatewayMetrics metrics) {
        this.translatorsBySymbol = Map.copyOf(translatorsBySymbol);
        this.snapshotRequested = Objects.requireNonNull(snapshotRequested, "snapshotRequested");
        this.metrics = Objects.requireNonNull(metrics, "metrics");
    }

    public void onMessage(BitfinexMessage message) {
        switch (message) {
            case SubscribedEvent subscribed -> onSubscribed(subscribed);
            case ConfEvent conf -> onConf(conf);
            case BookSnapshot snapshot -> {
                String symbol = accept(snapshot.chanId(), snapshot.sequence());
                if (symbol != null) {
                    translatorsBySymbol.get(symbol).onSnapshot(snapshot.orders());
                    metrics.snapshotLoaded(symbol);
                }
            }
            case BookUpdate update -> {
                String symbol = accept(update.chanId(), update.sequence());
                if (symbol != null) {
                    translatorsBySymbol.get(symbol).onUpdate(update.order());
                }
            }
            case Heartbeat heartbeat -> accept(heartbeat.chanId(), heartbeat.sequence());
            case ErrorEvent error -> { }
            case OtherEvent other -> { }
        }
    }

    public void resynchronize() {
        symbolsByChanId.clear();
        lastSequence = NOT_TRACKING;
        snapshotRequested.set(true);
    }

    private void onConf(ConfEvent conf) {
        if (!CONF_OK.equals(conf.status()) || (conf.flags() & BitfinexWebSocketClient.SEQUENCE_FLAG) == 0) {
            throw new IllegalStateException(
                    "Bitfinex sequence numbers not enabled: status=" + conf.status() + ", flags=" + conf.flags());
        }
    }

    private void onSubscribed(SubscribedEvent subscribed) {
        String symbol = subscribed.symbol();
        if (!translatorsBySymbol.containsKey(symbol)) {
            throw new IllegalStateException("Unknown Bitfinex symbol: " + symbol);
        }

        if (symbolsByChanId.containsValue(symbol)) {
            symbolsByChanId.clear();
            lastSequence = NOT_TRACKING;
        }
        symbolsByChanId.put(subscribed.chanId(), symbol);
    }

    private String accept(long chanId, long sequence) {
        String symbol = symbolsByChanId.get(chanId);
        if (symbol == null) {
            return null;
        }

        if (lastSequence != NOT_TRACKING && sequence != lastSequence + 1) {
            resynchronize();
            return null;
        }

        lastSequence = sequence;
        return symbol;
    }
}
