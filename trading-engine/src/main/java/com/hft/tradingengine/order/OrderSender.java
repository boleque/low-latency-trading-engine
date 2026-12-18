package com.hft.tradingengine.order;

import com.hft.tradingengine.orderbook.Side;

public interface OrderSender {

    void sendNewOrder(long clientOrderId, long instrumentId, Side side, long price, long quantity);

    void sendCancel(long clientOrderId);
}
