package com.hft.tradingengine.marketdata;

import java.util.Objects;

import org.agrona.ErrorHandler;
import org.agrona.collections.Long2ObjectHashMap;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import com.hft.marketdata.MarketDataListener;
import com.hft.marketdata.sbe.Side;
import com.hft.tradingengine.metrics.EngineMetrics;
import com.hft.tradingengine.orderbook.OperationResult;
import com.hft.tradingengine.orderbook.OrderBookManager;
import com.hft.tradingengine.strategy.Strategy;

public final class OrderBookUpdater implements MarketDataListener {

    private static final Logger LOGGER = LoggerFactory.getLogger(OrderBookUpdater.class);

    private final OrderBookManager orderBookManager;
    private final Long2ObjectHashMap<Strategy[]> strategiesByInstrumentId;
    private final EngineMetrics metrics;
    private final ErrorHandler errorHandler;

    public OrderBookUpdater(
            OrderBookManager orderBookManager,
            Long2ObjectHashMap<Strategy[]> strategiesByInstrumentId,
            EngineMetrics metrics,
            ErrorHandler errorHandler
    ) {
        this.orderBookManager = Objects.requireNonNull(orderBookManager, "orderBookManager");
        this.strategiesByInstrumentId = Objects.requireNonNull(strategiesByInstrumentId, "strategiesByInstrumentId");
        this.metrics = Objects.requireNonNull(metrics, "metrics");
        this.errorHandler = Objects.requireNonNull(errorHandler, "errorHandler");
    }

    @Override
    public void onOrderAdd(long instrumentId, long sequenceNumber, long orderId, Side side, long price, long quantity) {
        try {
            OperationResult result = orderBookManager.addOrder(
                    instrumentId, sequenceNumber, orderId, price, quantity, toDomainSide(side));
            report(result, instrumentId, orderId);
            if (result == OperationResult.APPLIED) {
                notifyStrategies(instrumentId);
            }
        } catch (RuntimeException e) {
            errorHandler.onError(e);
        }
    }

    @Override
    public void onOrderModify(long instrumentId, long sequenceNumber, long orderId, long quantity) {
        try {

            OperationResult result = orderBookManager.modifyOrder(instrumentId, sequenceNumber, orderId, quantity);
            report(result, instrumentId, orderId);
            if (result == OperationResult.APPLIED) {
                notifyStrategies(instrumentId);
            }
        } catch (RuntimeException e) {
            errorHandler.onError(e);
        }
    }

    @Override
    public void onOrderDelete(long instrumentId, long sequenceNumber, long orderId) {
        try {
            OperationResult result = orderBookManager.deleteOrder(instrumentId, sequenceNumber, orderId);
            report(result, instrumentId, orderId);
            if (result == OperationResult.APPLIED) {
                notifyStrategies(instrumentId);
            }
        } catch (RuntimeException e) {
            errorHandler.onError(e);
        }
    }

    @Override
    public void onSnapshotStart(long instrumentId, long sequenceNumber, long expectedOrderCount) {
        LOGGER.info("Snapshot start instrumentId={} sequenceNumber={} expectedOrderCount={}",
                instrumentId, sequenceNumber, expectedOrderCount);
        try {
            reportSnapshot(orderBookManager.startSnapshotSync(instrumentId, sequenceNumber, expectedOrderCount),
                    instrumentId, sequenceNumber);
            updateBookLive(instrumentId);
        } catch (RuntimeException e) {
            errorHandler.onError(e);
        }
    }

    @Override
    public void onSnapshotOrder(long instrumentId, long orderId, Side side, long price, long quantity) {
        LOGGER.debug("Snapshot order instrumentId={} orderId={} side={} price={} quantity={}",
                instrumentId, orderId, side, price, quantity);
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
            OperationResult result = orderBookManager.endSnapshotSync(instrumentId, sequenceNumber);
            LOGGER.info("Snapshot end instrumentId={} sequenceNumber={} result={}", instrumentId, sequenceNumber, result);
            reportSnapshot(result, instrumentId, sequenceNumber);
            updateBookLive(instrumentId);
            if (result == OperationResult.APPLIED) {
                notifyStrategies(instrumentId);
            }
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

    private void notifyStrategies(long instrumentId) {
        Strategy[] strategies = strategiesByInstrumentId.get(instrumentId);
        if (strategies == null) {
            return;
        }
        for (Strategy strategy : strategies) {
            strategy.onOrderBookUpdate(instrumentId);
        }
    }

    /** Called only when the state of the book can change: on a snapshot and on a rejected operation. */
    private void updateBookLive(long instrumentId) {
        metrics.bookLive(instrumentId, orderBookManager.isLive(instrumentId));
    }

    private void report(OperationResult result, long instrumentId, long orderId) {
        if (isRejected(result)) {
            updateBookLive(instrumentId);
            errorHandler.onError(new IllegalStateException("Order book operation rejected: " + result
                    + ", instrumentId=" + instrumentId + ", orderId=" + orderId));
        }
    }

    private void reportSnapshot(OperationResult result, long instrumentId, long sequenceNumber) {
        if (isRejected(result)) {
            errorHandler.onError(new IllegalStateException("Order book operation rejected: " + result
                    + ", instrumentId=" + instrumentId + ", sequenceNumber=" + sequenceNumber));
        }
    }

    private static boolean isRejected(OperationResult result) {
        return result != OperationResult.APPLIED && result != OperationResult.IGNORED;
    }

    private static com.hft.tradingengine.orderbook.Side toDomainSide(Side side) {
        return switch (side) {
            case BID -> com.hft.tradingengine.orderbook.Side.BID;
            case ASK -> com.hft.tradingengine.orderbook.Side.ASK;
            case NULL_VAL -> null;
        };
    }
}
