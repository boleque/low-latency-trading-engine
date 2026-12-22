package com.hft.tradingengine.order;

import java.util.Objects;

import org.agrona.collections.Long2ObjectHashMap;
import org.agrona.concurrent.EpochClock;

import com.hft.order.OrderCommandPublisher;
import com.hft.tradingengine.strategy.Direction;
import com.hft.tradingengine.strategy.SignalListener;

public final class OrderManager implements SignalListener {

    private final OrderCommandPublisher orderCommandPublisher;
    private final Long2ObjectHashMap<InstrumentState> statesByInstrumentId = new Long2ObjectHashMap<>();
    private long nextClientOrderId;

    public OrderManager(OrderCommandPublisher orderCommandPublisher, long[] instrumentIds, EpochClock clock) {
        this.orderCommandPublisher = Objects.requireNonNull(orderCommandPublisher, "orderCommandPublisher");
        for (long instrumentId : instrumentIds) {
            statesByInstrumentId.put(instrumentId, new InstrumentState(instrumentId));
        }
        nextClientOrderId = clock.time();
    }

    @Override
    public void onSignal(long instrumentId, Direction direction, double strength, long bidPrice, long askPrice) {
        InstrumentState instrumentState = statesByInstrumentId.get(instrumentId);
        if (instrumentState.getOrderState() != OrderState.NONE) {
            // order is already send, accepted by exchange or canceled
            return;
        }
        if (direction == Direction.BUY && instrumentState.getPosition() == 0) {
            // TBD
        } else if (direction == Direction.SELL) {
            // TBD
        }
    }

    private void sendNewOrder() {
        nextClientOrderId++;
        // long clientOrderId, long instrumentId, Side side, long price, long quantity, boolean postOnly
    }
}
