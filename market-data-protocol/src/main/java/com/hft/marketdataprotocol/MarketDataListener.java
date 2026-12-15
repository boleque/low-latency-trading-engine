package com.hft.marketdataprotocol;

import com.hft.marketdataprotocol.sbe.Side;

public interface MarketDataListener {

    void onOrderAdd(long instrumentId, long sequenceNumber, long orderId, Side side, long price, long quantity);

    void onOrderModify(long instrumentId, long sequenceNumber, long orderId, long quantity);

    void onOrderDelete(long instrumentId, long sequenceNumber, long orderId);

    void onSnapshotStart(long instrumentId, long sequenceNumber, long expectedOrderCount);

    void onSnapshotOrder(long instrumentId, long orderId, Side side, long price, long quantity);

    void onSnapshotEnd(long instrumentId, long sequenceNumber);

    void onUnknown(int schemaId, int templateId);

    void onMalformed(int templateId, int length);
}
