package com.hft.tradingengine.orderbookmanager;

import com.hft.tradingengine.orderbook.OperationResult;
import com.hft.tradingengine.orderbook.Side;

public interface OrderBookManager {
    // Snapshot synchronization
    void startSnapshotSync(long instrumentId, long sequenceNumber, long expectedOrderCount);

    OperationResult addSnapshot(long instrumentId, long orderId, long price, long quantity, Side side);

    void endSnapshotSync(long instrumentId, long sequenceNumber);

    // Incremental updates
    OperationResult addOrder(long instrumentId, long sequenceNumber, long orderId, long price, long quantity, Side side);

    OperationResult modifyOrder(long instrumentId, long sequenceNumber, long orderId, long newQuantity);

    OperationResult deleteOrder(
        long instrumentId,
        long sequenceNumber,
        long orderId
    );
}
