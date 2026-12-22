package com.hft.gatewayout;

import java.util.Objects;

import org.agrona.concurrent.UnsafeBuffer;

import com.hft.exchangeconnector.ExchangeWebSocket;
import com.hft.gatewayout.acl.bitfinex.BitfinexMessageBuilder;
import com.hft.order.OrderCommandListener;
import com.hft.order.sbe.Side;

public final class BitfinexOrderCommandListener implements OrderCommandListener {

    private static final int COMMAND_CAPACITY = 512;

    private final BitfinexMessageBuilder messageBuilder;
    private final ExchangeWebSocket webSocket;
    private final UnsafeBuffer command = new UnsafeBuffer(new byte[COMMAND_CAPACITY]);

    public BitfinexOrderCommandListener(BitfinexMessageBuilder messageBuilder, ExchangeWebSocket webSocket) {
        this.messageBuilder = Objects.requireNonNull(messageBuilder, "messageBuilder");
        this.webSocket = Objects.requireNonNull(webSocket, "webSocket");
    }

    @Override
    public void onNewOrder(
            long clientOrderId, long instrumentId, Side side, long price, long quantity, boolean postOnly) {
        long amount = side == Side.BUY ? quantity : -quantity;
        int flags = postOnly ? BitfinexMessageBuilder.POST_ONLY_FLAG : 0;
        int length = messageBuilder.newOrder(command, 0, clientOrderId, instrumentId, amount, price, flags);
        if (!webSocket.send(command, 0, length)) {
            throw new IllegalStateException("New order is not sent to the exchange: clientOrderId=" + clientOrderId);
        }
    }

    @Override
    public void onCancelOrder(long clientOrderId, long instrumentId) {
    }
}
