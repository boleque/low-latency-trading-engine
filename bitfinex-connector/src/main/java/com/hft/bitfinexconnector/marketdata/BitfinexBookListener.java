package com.hft.bitfinexconnector.marketdata;

import org.agrona.DirectBuffer;

public interface BitfinexBookListener {

    void onSubscribed(long chanId, long instrumentId);

    void onConf(boolean ok, long flags);

    void onError(int code, DirectBuffer buffer, int textOffset, int textLength);

    void onSnapshotStart(long chanId, long sequence, int orderCount);

    void onSnapshotOrder(long orderId, long price, long amount);

    void onSnapshotEnd();

    void onUpdate(long chanId, long sequence, long orderId, long price, long amount);

    void onHeartbeat(long chanId, long sequence);
}
