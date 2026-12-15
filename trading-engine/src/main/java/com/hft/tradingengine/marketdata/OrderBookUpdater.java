package com.hft.tradingengine.marketdata;

import java.util.Objects;

import org.agrona.ErrorHandler;

import com.hft.marketdataprotocol.MarketDataListener;
import com.hft.marketdataprotocol.sbe.Side;
import com.hft.tradingengine.orderbookmanager.OrderBookManager;

public final class OrderBookUpdater implements MarketDataListener {

    private final OrderBookManager orderBookManager;
    private final ErrorHandler errorHandler;

    public OrderBookUpdater(OrderBookManager orderBookManager, ErrorHandler errorHandler) {
        this.orderBookManager = Objects.requireNonNull(orderBookManager, "orderBookManager");
        this.errorHandler = Objects.requireNonNull(errorHandler, "errorHandler");
    }

    @Override
    public void onOrderAdd(long instrumentId, long sequenceNumber, long orderId, Side side, long price, long quantity) {
        try {
            orderBookManager.addOrder(instrumentId, sequenceNumber, orderId, price, quantity, toDomainSide(side));
        } catch (RuntimeException e) {
            errorHandler.onError(e);
        }
    }

    @Override
    public void onOrderModify(long instrumentId, long sequenceNumber, long orderId, long quantity) {
        try {
            orderBookManager.modifyOrder(instrumentId, sequenceNumber, orderId, quantity);
        } catch (RuntimeException e) {
            errorHandler.onError(e);
        }
    }

    @Override
    public void onOrderDelete(long instrumentId, long sequenceNumber, long orderId) {
        try {
            orderBookManager.deleteOrder(instrumentId, sequenceNumber, orderId);
        } catch (RuntimeException e) {
            errorHandler.onError(e);
        }
    }

    @Override
    public void onSnapshotStart(long instrumentId, long sequenceNumber, long expectedOrderCount) {
        try {
            orderBookManager.startSnapshotSync(instrumentId, sequenceNumber, expectedOrderCount);
        } catch (RuntimeException e) {
            errorHandler.onError(e);
        }
    }

    @Override
    public void onSnapshotOrder(long instrumentId, long orderId, Side side, long price, long quantity) {
        try {
            orderBookManager.addSnapshot(instrumentId, orderId, price, quantity, toDomainSide(side));
        } catch (RuntimeException e) {
            errorHandler.onError(e);
        }
    }

    @Override
    public void onSnapshotEnd(long instrumentId, long sequenceNumber) {
        try {
            orderBookManager.endSnapshotSync(instrumentId, sequenceNumber);
        } catch (RuntimeException e) {
            errorHandler.onError(e);
        }
    }

    @Override
    public void onUnknown(int schemaId, int templateId) {
        errorHandler.onError(new IllegalStateException(
                "Unknown market data message: schemaId=" + schemaId + ", templateId=" + templateId));
    }

    @Override
    public void onMalformed(int templateId, int length) {
        errorHandler.onError(new IllegalStateException(
                "Malformed market data message: templateId=" + templateId + ", length=" + length));
    }

    private static com.hft.tradingengine.orderbook.model.Side toDomainSide(Side side) {
        return switch (side) {
            case BID -> com.hft.tradingengine.orderbook.model.Side.BID;
            case ASK -> com.hft.tradingengine.orderbook.model.Side.ASK;
            case NULL_VAL -> throw new IllegalArgumentException("Unexpected side: " + side);
        };
    }
}
