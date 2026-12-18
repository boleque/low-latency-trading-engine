package com.hft.tradingengine.order;

import java.util.Objects;

import org.agrona.collections.Long2ObjectHashMap;

import com.hft.tradingengine.strategy.Direction;
import com.hft.tradingengine.strategy.SignalListener;

public final class OrderManager implements SignalListener {

    private final OrderSender orderSender;
    private final Long2ObjectHashMap<InstrumentState> statesByInstrumentId = new Long2ObjectHashMap<>();
    private long nextClientOrderId = 1;

    public OrderManager(OrderSender orderSender) {
        this.orderSender = Objects.requireNonNull(orderSender, "orderSender");
    }

    @Override
    public void onSignal(long instrumentId, Direction direction, double strength, long bidPrice, long askPrice) {
    }

    public void onOrderAccepted(long clientOrderId) {
    }

    public void onOrderFilled(long clientOrderId, long quantity, long price) {
    }

    public void onOrderCancelled(long clientOrderId) {
    }

    public void onOrderRejected(long clientOrderId) {
    }
}
