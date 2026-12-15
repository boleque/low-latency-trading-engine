package com.hft.tradingengine.orderbookmanager;

import com.hft.tradingengine.orderbook.model.Side;

public interface OrderBookManager {
    // Snapshot synchronization
    void startSnapshotSync(long instrumentId, long sequenceNumber, long expectedOrderCount);

    void addSnapshot(long instrumentId, long orderId, long price, long quantity, Side side);

    void endSnapshotSync(long instrumentId, long sequenceNumber);

    // Incremental updates
    void addOrder(long instrumentId, long sequenceNumber, long orderId, long price, long quantity, Side side);

    void modifyOrder(long instrumentId, long sequenceNumber, long orderId, long newQuantity);

    void deleteOrder(
        long instrumentId,
        long sequenceNumber,
        long orderId
    );
}
