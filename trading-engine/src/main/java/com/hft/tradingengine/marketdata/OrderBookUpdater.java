package com.hft.tradingengine.marketdata;

import java.util.Objects;

import org.agrona.ErrorHandler;

import com.hft.marketdataprotocol.MarketDataListener;
import com.hft.marketdataprotocol.sbe.Side;
import com.hft.tradingengine.orderbook.OperationResult;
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
            report(orderBookManager.addOrder(instrumentId, sequenceNumber, orderId, price, quantity, toDomainSide(side)),
                    instrumentId, orderId);
        } catch (RuntimeException e) {
            errorHandler.onError(e);
        }
    }

    @Override
    public void onOrderModify(long instrumentId, long sequenceNumber, long orderId, long quantity) {
        try {
            report(orderBookManager.modifyOrder(instrumentId, sequenceNumber, orderId, quantity), instrumentId, orderId);
        } catch (RuntimeException e) {
            errorHandler.onError(e);
        }
    }

    @Override
    public void onOrderDelete(long instrumentId, long sequenceNumber, long orderId) {
        try {
            report(orderBookManager.deleteOrder(instrumentId, sequenceNumber, orderId), instrumentId, orderId);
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
            report(orderBookManager.addSnapshot(instrumentId, orderId, price, quantity, toDomainSide(side)),
                    instrumentId, orderId);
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

    private void report(OperationResult result, long instrumentId, long orderId) {
        if (result != OperationResult.APPLIED && result != OperationResult.IGNORED) {
            errorHandler.onError(new IllegalStateException("Order book operation rejected: " + result
                    + ", instrumentId=" + instrumentId + ", orderId=" + orderId));
        }
    }

    private static com.hft.tradingengine.orderbook.Side toDomainSide(Side side) {
        return switch (side) {
            case BID -> com.hft.tradingengine.orderbook.Side.BID;
            case ASK -> com.hft.tradingengine.orderbook.Side.ASK;
            case NULL_VAL -> throw new IllegalArgumentException("Unexpected side: " + side);
        };
    }
}
