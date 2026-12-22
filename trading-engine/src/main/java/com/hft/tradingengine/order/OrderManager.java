package com.hft.tradingengine.order;

import java.util.Objects;

import org.agrona.collections.Long2ObjectHashMap;

import com.hft.order.OrderCommandPublisher;
import com.hft.tradingengine.strategy.Direction;
import com.hft.tradingengine.strategy.SignalListener;

public final class OrderManager implements SignalListener {

    private final OrderCommandPublisher orderCommandPublisher;
    private final Long2ObjectHashMap<InstrumentState> statesByInstrumentId = new Long2ObjectHashMap<>();
    private long nextClientOrderId = 1;

    public OrderManager(OrderCommandPublisher orderCommandPublisher) {
        this.orderCommandPublisher = Objects.requireNonNull(orderCommandPublisher, "orderCommandPublisher");
    }

    @Override
    public void onSignal(long instrumentId, Direction direction, double strength, long bidPrice, long askPrice) {
    }
}
