package com.hft.bitfinexconnector.marketdata;

import java.util.Objects;

import org.agrona.collections.Long2LongHashMap;

import com.hft.marketdata.MarketDataListener;
import com.hft.marketdata.sbe.Side;

public final class BitfinexTranslator {

    private static final long NULL_PRICE = Long.MIN_VALUE;

    private final long instrumentId;
    private final MarketDataListener listener;
    private final Long2LongHashMap pricesById = new Long2LongHashMap(NULL_PRICE);
    private long sequenceNumber;

    public BitfinexTranslator(long instrumentId, MarketDataListener listener) {
        this.instrumentId = instrumentId;
        this.listener = Objects.requireNonNull(listener, "listener");
    }

    public long instrumentId() {
        return instrumentId;
    }

    public void onSnapshotStart(int orderCount) {
        pricesById.clear();
        resetSequenceNumber();
        listener.onSnapshotStart(instrumentId, sequenceNumber, orderCount);
    }

    public void onSnapshotOrder(long orderId, long price, long amount) {
        pricesById.put(orderId, price);
        listener.onSnapshotOrder(instrumentId, orderId, toSide(amount), price, Math.abs(amount));
    }

    public void onSnapshotEnd() {
        listener.onSnapshotEnd(instrumentId, sequenceNumber);
    }

    public void onUpdate(long orderId, long price, long amount) {
        long knownPrice = pricesById.get(orderId);

        if (price == 0) {
            if (knownPrice != NULL_PRICE) {
                pricesById.remove(orderId);
                listener.onOrderDelete(instrumentId, nextSequenceNumber(), orderId);
            }
            return;
        }

        long quantity = Math.abs(amount);
        if (knownPrice == price) {
            listener.onOrderModify(instrumentId, nextSequenceNumber(), orderId, quantity);
            return;
        }

        if (knownPrice != NULL_PRICE) {
            listener.onOrderDelete(instrumentId, nextSequenceNumber(), orderId);
        }
        pricesById.put(orderId, price);
        listener.onOrderAdd(instrumentId, nextSequenceNumber(), orderId, toSide(amount), price, quantity);
    }

    private long nextSequenceNumber() {
        sequenceNumber++;
        return sequenceNumber;
    }

    private void resetSequenceNumber() {
        sequenceNumber = 0;
    }

    private static Side toSide(long amount) {
        return amount > 0 ? Side.BID : Side.ASK;
    }
}
