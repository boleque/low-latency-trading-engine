package com.hft.tradingengine.orderbook;

public interface OrderBookManager {
    boolean isLive(long instrumentId);

    long getLevelPrice(long instrumentId, Side side, int level);

    long getLevelQuantity(long instrumentId, Side side, int level);

    // Snapshot synchronization
    OperationResult startSnapshotSync(long instrumentId, long sequenceNumber, long expectedOrderCount);

    OperationResult addSnapshot(long instrumentId, long orderId, long price, long quantity, Side side);

    OperationResult endSnapshotSync(long instrumentId, long sequenceNumber);

    // Incremental updates
    OperationResult addOrder(long instrumentId, long sequenceNumber, long orderId, long price, long quantity, Side side);

    OperationResult modifyOrder(long instrumentId, long sequenceNumber, long orderId, long newQuantity);

    OperationResult deleteOrder(
        long instrumentId,
        long sequenceNumber,
        long orderId
    );
}
