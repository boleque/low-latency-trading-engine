package com.hft.tradingengine.order;

import com.hft.tradingengine.orderbook.Side;

/**
 * What OrderManager knows about one instrument: position and single current order.
 * One instance per instrument, kept in OrderManager by instrument id.
 */
public final class InstrumentState {

    /** Instrument this state belongs to. */
    final long instrumentId;
    /** Amount held, scaled by 10^8; changed only by OrderFilled, never negative. */
    long position;
    /** Client id of the current order; meaningful only when orderState is not NONE. */
    long clientOrderId;
    /** Side of the current order. */
    Side side;
    /** Limit price of the current order, scaled by 10^8. */
    long price;
    /** Quantity of the current order, scaled by 10^8. */
    long quantity;
    /** Lifecycle stage of the current order; NONE means a new order may be sent. */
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
