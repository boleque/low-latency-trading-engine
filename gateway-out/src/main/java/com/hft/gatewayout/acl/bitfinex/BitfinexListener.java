package com.hft.gatewayout.acl.bitfinex;

import org.agrona.DirectBuffer;

public interface BitfinexListener {

    void onAuth(boolean success, int code, DirectBuffer message, int messageOffset, int messageLength);

    void onError(int code, DirectBuffer message, int messageOffset, int messageLength);

    void onHeartbeat();

    void onOrderSnapshotStart();

    void onOrder(OrderEvent event, long orderId, long cid, long instrumentId,
                 long amount, long amountOrig, OrderStatus status, long price, long priceAvg);

    void onOrderSnapshotEnd();

    void onTrade(TradeEvent event, long tradeId, long orderId, long cid, long instrumentId,
                 long execAmount, long execPrice, boolean maker, long fee);

    void onWalletSnapshotStart();

    void onWallet(long instrumentId, long balance);

    void onWalletSnapshotEnd();

    void onNotification(NotificationType type, boolean success, long orderId, long cid,
                        DirectBuffer text, int textOffset, int textLength);
}
