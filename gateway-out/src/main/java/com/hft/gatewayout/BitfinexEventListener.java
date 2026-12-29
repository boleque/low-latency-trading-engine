package com.hft.gatewayout;

import java.util.Objects;

import org.agrona.DirectBuffer;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import com.hft.bitfinexconnector.out.BitfinexListener;
import com.hft.bitfinexconnector.out.NotificationType;
import com.hft.bitfinexconnector.out.OrderEvent;
import com.hft.bitfinexconnector.out.OrderStatus;
import com.hft.bitfinexconnector.out.TradeEvent;
import com.hft.gatewayout.metrics.GatewayMetrics;

public final class BitfinexEventListener implements BitfinexListener {

    private static final Logger LOGGER = LoggerFactory.getLogger(BitfinexEventListener.class);

    private final GatewayMetrics metrics;

    public BitfinexEventListener(GatewayMetrics metrics) {
        this.metrics = Objects.requireNonNull(metrics, "metrics");
    }

    @Override
    public void onAuth(boolean success, int code, DirectBuffer message, int messageOffset, int messageLength) {
        metrics.authenticated(success);
        if (success) {
            LOGGER.info("Bitfinex auth OK");
        } else {
            LOGGER.error("Bitfinex auth FAILED code={} msg={}", code,
                    message.getStringWithoutLengthAscii(messageOffset, messageLength));
        }
    }

    @Override
    public void onError(int code, DirectBuffer message, int messageOffset, int messageLength) {
    }

    @Override
    public void onHeartbeat() {
    }

    @Override
    public void onOrderSnapshotStart() {
    }

    @Override
    public void onOrder(OrderEvent event, long orderId, long cid, long instrumentId,
                        long amount, long amountOrig, OrderStatus status, long price, long priceAvg) {
        LOGGER.info("Bitfinex order event={} orderId={} cid={} instrumentId={} amount={} amountOrig={} status={} price={} priceAvg={}",
                event, orderId, cid, instrumentId, amount, amountOrig, status, price, priceAvg);
    }

    @Override
    public void onOrderSnapshotEnd() {
    }

    @Override
    public void onTrade(TradeEvent event, long tradeId, long orderId, long cid, long instrumentId,
                        long execAmount, long execPrice, boolean maker, long fee) {
    }

    @Override
    public void onWalletSnapshotStart() {
    }

    @Override
    public void onWallet(long instrumentId, long balance) {
    }

    @Override
    public void onWalletSnapshotEnd() {
    }

    @Override
    public void onNotification(NotificationType type, boolean success, long orderId, long cid,
                               DirectBuffer text, int textOffset, int textLength) {
        if (type == NotificationType.NEW_ORDER) {
            metrics.orderResponse(success);
        }
        LOGGER.info("Bitfinex notification type={} success={} orderId={} cid={} text={}",
                type, success, orderId, cid, text.getStringWithoutLengthAscii(textOffset, textLength));
    }
}
