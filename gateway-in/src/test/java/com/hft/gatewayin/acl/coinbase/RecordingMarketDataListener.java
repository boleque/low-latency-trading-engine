package com.hft.gatewayin.acl.coinbase;

import java.util.ArrayList;
import java.util.List;

import com.hft.marketdata.MarketDataListener;

public final class RecordingMarketDataListener implements MarketDataListener {

    public final List<List<Object>> calls = new ArrayList<>();

    @Override
    public void onOrderAdd(long instrumentId, long sequenceNumber, long orderId,
                           com.hft.marketdata.sbe.Side side, long price, long quantity) {
        calls.add(List.of("orderAdd", instrumentId, sequenceNumber, orderId, side, price, quantity));
    }

    @Override
    public void onOrderModify(long instrumentId, long sequenceNumber, long orderId, long quantity) {
        calls.add(List.of("orderModify", instrumentId, sequenceNumber, orderId, quantity));
    }

    @Override
    public void onOrderDelete(long instrumentId, long sequenceNumber, long orderId) {
        calls.add(List.of("orderDelete", instrumentId, sequenceNumber, orderId));
    }

    @Override
    public void onSnapshotStart(long instrumentId, long sequenceNumber, long expectedOrderCount) {
        calls.add(List.of("snapshotStart", instrumentId, sequenceNumber, expectedOrderCount));
    }

    @Override
    public void onSnapshotOrder(long instrumentId, long orderId, com.hft.marketdata.sbe.Side side,
                                long price, long quantity) {
        calls.add(List.of("snapshotOrder", instrumentId, orderId, side, price, quantity));
    }

    @Override
    public void onSnapshotEnd(long instrumentId, long sequenceNumber) {
        calls.add(List.of("snapshotEnd", instrumentId, sequenceNumber));
    }

    @Override
    public void onUnknown(int schemaId, int templateId) {
        calls.add(List.of("unknown", schemaId, templateId));
    }

    @Override
    public void onMalformed(int templateId, int length) {
        calls.add(List.of("malformed", templateId, length));
    }
}
