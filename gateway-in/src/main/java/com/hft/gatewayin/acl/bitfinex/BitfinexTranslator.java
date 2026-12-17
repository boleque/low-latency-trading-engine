package com.hft.gatewayin.acl.bitfinex;

import java.math.BigDecimal;
import java.util.List;
import java.util.Objects;

import org.agrona.collections.Long2LongHashMap;

import com.hft.marketdata.MarketDataListener;
import com.hft.marketdata.sbe.Side;

public final class BitfinexTranslator {

    private static final int SCALE = 8;
    private static final long NULL_PRICE = Long.MIN_VALUE;

    private final long instrumentId;
    private final MarketDataListener listener;
    private final Long2LongHashMap pricesById = new Long2LongHashMap(NULL_PRICE);
    private long sequenceNumber;

    public BitfinexTranslator(long instrumentId, MarketDataListener listener) {
        this.instrumentId = instrumentId;
        this.listener = Objects.requireNonNull(listener, "listener");
    }

    public void onSnapshot(List<BitfinexOrder> orders) {
        pricesById.clear();
        resetSequenceNumber();

        listener.onSnapshotStart(instrumentId, sequenceNumber, orders.size());
        for (BitfinexOrder order : orders) {
            long price = toScaled(order.price());
            pricesById.put(order.orderId(), price);
            listener.onSnapshotOrder(instrumentId, order.orderId(), toSide(order.amount()), price,
                    toQuantity(order.amount()));
        }
        listener.onSnapshotEnd(instrumentId, sequenceNumber);
    }

    public void onUpdate(BitfinexOrder order) {
        long orderId = order.orderId();
        long knownPrice = pricesById.get(orderId);

        if (order.price().signum() == 0) {
            if (knownPrice != NULL_PRICE) {
                pricesById.remove(orderId);
                listener.onOrderDelete(instrumentId, nextSequenceNumber(), orderId);
            }
            return;
        }

        long price = toScaled(order.price());
        long quantity = toQuantity(order.amount());
        if (knownPrice == price) {
            listener.onOrderModify(instrumentId, nextSequenceNumber(), orderId, quantity);
            return;
        }

        if (knownPrice != NULL_PRICE) {
            listener.onOrderDelete(instrumentId, nextSequenceNumber(), orderId);
        }
        pricesById.put(orderId, price);
        listener.onOrderAdd(instrumentId, nextSequenceNumber(), orderId, toSide(order.amount()), price, quantity);
    }

    private long nextSequenceNumber() {
        sequenceNumber++;
        return sequenceNumber;
    }

    private void resetSequenceNumber() {
        sequenceNumber = 0;
    }

    private static long toScaled(BigDecimal value) {
        return value.movePointRight(SCALE).longValueExact();
    }

    private static long toQuantity(BigDecimal amount) {
        return toScaled(amount.abs());
    }

    private static Side toSide(BigDecimal amount) {
        return amount.signum() > 0 ? Side.BID : Side.ASK;
    }
}
