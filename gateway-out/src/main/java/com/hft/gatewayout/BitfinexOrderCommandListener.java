package com.hft.gatewayout;

import java.util.Objects;

import org.agrona.concurrent.UnsafeBuffer;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import com.hft.exchangeconnector.ExchangeWebSocket;
import com.hft.bitfinexconnector.out.BitfinexMessageBuilder;
import com.hft.gatewayout.metrics.GatewayMetrics;
import com.hft.order.OrderCommandListener;
import com.hft.order.sbe.Side;

public final class BitfinexOrderCommandListener implements OrderCommandListener {

    private static final Logger LOGGER = LoggerFactory.getLogger(BitfinexOrderCommandListener.class);

    /**
     * Largest command the outbound ring buffer accepts. Agrona's OneToOneRingBuffer limits one message
     * to capacity / 8 ({@code maxMsgLength = capacity >> 3} in its constructor), so a 4096-byte ring buffer
     * takes at most 512 bytes. The limit comes from the ring buffer, not from Bitfinex.
     * A new order command is about 150 bytes.
     */
    private static final int COMMAND_CAPACITY = 512;

    private final BitfinexMessageBuilder messageBuilder;
    private final ExchangeWebSocket webSocket;
    private final GatewayMetrics metrics;
    private final UnsafeBuffer command = new UnsafeBuffer(new byte[COMMAND_CAPACITY]);

    public BitfinexOrderCommandListener(
            BitfinexMessageBuilder messageBuilder, ExchangeWebSocket webSocket, GatewayMetrics metrics) {
        this.messageBuilder = Objects.requireNonNull(messageBuilder, "messageBuilder");
        this.webSocket = Objects.requireNonNull(webSocket, "webSocket");
        this.metrics = Objects.requireNonNull(metrics, "metrics");
    }

    @Override
    public void onNewOrder(
            long clientOrderId, long instrumentId, Side side, long price, long quantity, boolean postOnly) {
        long amount = side == Side.BUY ? quantity : -quantity;
        int flags = postOnly ? BitfinexMessageBuilder.POST_ONLY_FLAG : 0;
        int length = messageBuilder.newOrder(command, 0, clientOrderId, instrumentId, amount, price, flags);
        LOGGER.info("Sending new order: {}", command.getStringWithoutLengthAscii(0, length));
        if (!webSocket.send(command, 0, length)) {
            throw new IllegalStateException("New order is not sent to the exchange: clientOrderId=" + clientOrderId);
        }
        metrics.orderSent();
    }

    @Override
    public void onCancelOrder(long clientOrderId, long instrumentId) {
    }
}
