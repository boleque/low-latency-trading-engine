package com.hft.marketdataprotocol;

import java.util.ArrayList;
import java.util.List;

import com.hft.marketdataprotocol.sbe.Side;

final class RecordingMarketDataListener implements MarketDataListener {

    final List<List<Object>> calls = new ArrayList<>();

    @Override
    public void onOrderAdd(
            long instrumentId, long sequenceNumber, long orderId, Side side, long price, long quantity) {
        calls.add(List.of("onOrderAdd", instrumentId, sequenceNumber, orderId, side, price, quantity));
    }

    @Override
    public void onOrderModify(long instrumentId, long sequenceNumber, long orderId, long quantity) {
        calls.add(List.of("onOrderModify", instrumentId, sequenceNumber, orderId, quantity));
    }

    @Override
    public void onOrderDelete(long instrumentId, long sequenceNumber, long orderId) {
        calls.add(List.of("onOrderDelete", instrumentId, sequenceNumber, orderId));
    }

    @Override
    public void onSnapshotStart(long instrumentId, long sequenceNumber, long expectedOrderCount) {
        calls.add(List.of("onSnapshotStart", instrumentId, sequenceNumber, expectedOrderCount));
    }

    @Override
    public void onSnapshotOrder(long instrumentId, long orderId, Side side, long price, long quantity) {
        calls.add(List.of("onSnapshotOrder", instrumentId, orderId, side, price, quantity));
    }

    @Override
    public void onSnapshotEnd(long instrumentId, long sequenceNumber) {
        calls.add(List.of("onSnapshotEnd", instrumentId, sequenceNumber));
    }

    @Override
    public void onUnknown(int schemaId, int templateId) {
        calls.add(List.of("onUnknown", schemaId, templateId));
    }

    @Override
    public void onMalformed(int templateId, int length) {
        calls.add(List.of("onMalformed", templateId, length));
    }
}
