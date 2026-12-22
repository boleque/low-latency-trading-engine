package com.hft.order;

import com.hft.order.sbe.Side;

public interface OrderCommandListener {

    void onNewOrder(long clientOrderId, long instrumentId, Side side, long price, long quantity, boolean postOnly);

    void onCancelOrder(long clientOrderId, long instrumentId);
}
