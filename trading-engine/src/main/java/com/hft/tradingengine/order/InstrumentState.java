package com.hft.tradingengine.order;

import com.hft.tradingengine.orderbook.Side;

public final class InstrumentState {

    final long instrumentId;
    long position;
    long clientOrderId;
    Side side;
    long price;
    long quantity;
    OrderState orderState = OrderState.NONE;

    InstrumentState(long instrumentId) {
        this.instrumentId = instrumentId;
    }

    public long getInstrumentId() {
        return instrumentId;
    }

    public long getPosition() {
        return position;
    }

    public long getClientOrderId() {
        return clientOrderId;
    }

    public Side getSide() {
        return side;
    }

    public long getPrice() {
        return price;
    }

    public long getQuantity() {
        return quantity;
    }

    public OrderState getOrderState() {
        return orderState;
    }
}
