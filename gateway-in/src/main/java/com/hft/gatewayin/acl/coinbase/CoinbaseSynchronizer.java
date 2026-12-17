package com.hft.gatewayin.acl.coinbase;

import java.util.Objects;
import java.util.function.Supplier;

public final class CoinbaseSynchronizer {

    private enum State {
        SYNCING,
        LIVE
    }

    private final Supplier<OrderBookSnapshot> snapshotSource;
    private final CoinbaseTranslator translator;
    private State state = State.SYNCING;
    private long lastSequence;

    public CoinbaseSynchronizer(Supplier<OrderBookSnapshot> snapshotSource, CoinbaseTranslator translator) {
        this.snapshotSource = Objects.requireNonNull(snapshotSource, "snapshotSource");
        this.translator = Objects.requireNonNull(translator, "translator");
    }

    public void onMessage(CoinbaseMessage message) {
        long sequence = message.sequence();
        if (state == State.SYNCING || sequence > lastSequence + 1) {
            OrderBookSnapshot snapshot = snapshotSource.get();
            // snapshot lags, rare edge case
            if (snapshot.sequence() < sequence - 1) {
                state = State.SYNCING;
                return;
            }
            translator.onSnapshot(snapshot);
            lastSequence = snapshot.sequence();
            state = State.LIVE;
        }

        // order is already in snapshot
        // throw it away to avoid duplication
        if (sequence <= lastSequence) {
            return;
        }

        lastSequence = sequence;
        translator.onMessage(message);
    }

    public void resynchronize() {
        state = State.SYNCING;
    }
}
