package com.hft.gatewayin.acl.coinbase;

import java.math.BigDecimal;
import java.util.List;
import java.util.Objects;

import org.agrona.collections.Long2LongHashMap;
import org.agrona.collections.Object2LongHashMap;

import com.hft.marketdata.MarketDataListener;

public final class CoinbaseTranslator {

    private static final int SCALE = 8;
    private static final long NULL_ORDER_ID = 0;
    private static final long NULL_QUANTITY = 0;

    private final long instrumentId;
    private final MarketDataListener listener;
    private final Object2LongHashMap<String> orderIdsByUuid = new Object2LongHashMap<>(NULL_ORDER_ID);
    private final Long2LongHashMap remainingById = new Long2LongHashMap(NULL_QUANTITY);
    private long nextOrderId = 1;
    private long sequenceNumber;

    public CoinbaseTranslator(long instrumentId, MarketDataListener listener) {
        this.instrumentId = instrumentId;
        this.listener = Objects.requireNonNull(listener, "listener");
    }

    public void onSnapshot(OrderBookSnapshot snapshot) {
        orderIdsByUuid.clear();
        remainingById.clear();
        resetSequenceNumber();

        listener.onSnapshotStart(instrumentId, sequenceNumber, snapshot.bids().size() + snapshot.asks().size());
        addSnapshotOrders(snapshot.bids(), com.hft.marketdata.sbe.Side.BID);
        addSnapshotOrders(snapshot.asks(), com.hft.marketdata.sbe.Side.ASK);
        listener.onSnapshotEnd(instrumentId, sequenceNumber);
    }

    public void onMessage(CoinbaseMessage message) {
        switch (message) {
            case OpenMessage open -> onOpen(open);
            case MatchMessage match -> onMatch(match);
            case ChangeMessage change -> onChange(change);
            case DoneMessage done -> onDone(done);
            case ReceivedMessage received -> { }
            case ActivateMessage activate -> { }
        }
    }

    private void addSnapshotOrders(List<SnapshotOrder> orders, com.hft.marketdata.sbe.Side side) {
        for (SnapshotOrder order : orders) {
            long orderId = register(order.orderId(), toScaled(order.size()));
            listener.onSnapshotOrder(instrumentId, orderId, side, toScaled(order.price()), toScaled(order.size()));
        }
    }

    private void onOpen(OpenMessage open) {
        long quantity = toScaled(open.remainingSize());
        long orderId = register(open.orderId(), quantity);
        listener.onOrderAdd(instrumentId, nextSequenceNumber(), orderId, toSide(open.side()),
                toScaled(open.price()), quantity);
    }

    private void onMatch(MatchMessage match) {
        long orderId = orderIdsByUuid.getValue(match.makerOrderId());
        if (orderId == NULL_ORDER_ID) {
            return;
        }

        long remaining = remainingById.get(orderId) - toScaled(match.size());
        if (remaining > 0) {
            remainingById.put(orderId, remaining);
            listener.onOrderModify(instrumentId, nextSequenceNumber(), orderId, remaining);
        } else {
            orderIdsByUuid.removeKey(match.makerOrderId());
            remainingById.remove(orderId);
            listener.onOrderDelete(instrumentId, nextSequenceNumber(), orderId);
        }
    }

    private void onChange(ChangeMessage change) {
        long orderId = orderIdsByUuid.getValue(change.orderId());
        if (orderId == NULL_ORDER_ID) {
            return;
        }

        long quantity = toScaled(change.newSize());
        remainingById.put(orderId, quantity);
        listener.onOrderModify(instrumentId, nextSequenceNumber(), orderId, quantity);
    }

    private void onDone(DoneMessage done) {
        long orderId = orderIdsByUuid.removeKey(done.orderId());
        if (orderId == NULL_ORDER_ID) {
            return;
        }

        remainingById.remove(orderId);
        listener.onOrderDelete(instrumentId, nextSequenceNumber(), orderId);
    }

    private long nextSequenceNumber() {
        sequenceNumber++;
        return sequenceNumber;
    }

    private void resetSequenceNumber() {
        sequenceNumber = 0;
    }

    private long register(String uuid, long quantity) {
        long orderId = nextOrderId++;
        orderIdsByUuid.put(uuid, orderId);
        remainingById.put(orderId, quantity);
        return orderId;
    }

    private static long toScaled(String value) {
        return new BigDecimal(value).movePointRight(SCALE).longValueExact();
    }

    private static com.hft.marketdata.sbe.Side toSide(Side side) {
        return switch (side) {
            case BUY -> com.hft.marketdata.sbe.Side.BID;
            case SELL -> com.hft.marketdata.sbe.Side.ASK;
        };
    }
}
