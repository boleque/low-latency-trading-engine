package com.hft.tradingengine.orderbook;

import org.agrona.collections.Long2ObjectHashMap;

import lombok.RequiredArgsConstructor;

@RequiredArgsConstructor
public class DefaultOrderBookManager implements OrderBookManager {

    private final OrderBookFactory orderBookFactory;

    private final Long2ObjectHashMap<OrderBookContext> contextsByInstrumentId;

    @Override
    public boolean isLive(long instrumentId) {
        OrderBookContext context = contextsByInstrumentId.get(instrumentId);
        return context != null && context.getState() == OrderBookState.LIVE;
    }

    @Override
    public long getLevelPrice(long instrumentId, Side side, int level) {
        OrderBookContext context = contextsByInstrumentId.get(instrumentId);
        return context != null ? context.getOrderBook().getLevelPrice(side, level) : OrderBook.NULL_PRICE;
    }

    @Override
    public long getLevelQuantity(long instrumentId, Side side, int level) {
        OrderBookContext context = contextsByInstrumentId.get(instrumentId);
        return context != null ? context.getOrderBook().getLevelQuantity(side, level) : 0;
    }

    @Override
    public OperationResult startSnapshotSync(
        long instrumentId, 
        long sequenceNumber, 
        long expectedOrderCount
    ) {
        if (expectedOrderCount < 0) {
            OrderBookContext existing = contextsByInstrumentId.get(instrumentId);
            if (existing != null) {
                existing.setState(OrderBookState.OUT_OF_SYNC);
            }
            return OperationResult.INVALID_ORDER_COUNT;
        }

        OrderBookContext context = contextsByInstrumentId.get(instrumentId);
        if (context == null) {
            context = OrderBookContext.builder()
                .orderBook(orderBookFactory.create())
                .build();
            contextsByInstrumentId.put(instrumentId, context);
        } else {
            context.getOrderBook().clear();
        }

        context.setState(OrderBookState.SYNC_IN_PROGRESS);
        context.setLastSequenceNumber(sequenceNumber);
        context.setExpectedOrderCount(expectedOrderCount);
        return OperationResult.APPLIED;
    }

    @Override
    public OperationResult addSnapshot(
        long instrumentId, 
        long orderId, 
        long price, 
        long quantity, 
        Side side
    ) {
        OrderBookContext context = contextsByInstrumentId.get(instrumentId);
        if (context == null) {
            return OperationResult.IGNORED;
        }

        if (context.getState() != OrderBookState.SYNC_IN_PROGRESS) {
            if (context.getState() == OrderBookState.LIVE) {
                context.setState(OrderBookState.OUT_OF_SYNC);
                return OperationResult.INVALID_STATE;
            }
            return OperationResult.IGNORED;
        }

        OperationResult result = context.getOrderBook().addOrder(orderId, price, quantity, side);
        if (result != OperationResult.APPLIED) {
            context.setState(OrderBookState.OUT_OF_SYNC);
        }
        return result;
    }

    @Override
    public OperationResult endSnapshotSync(long instrumentId, long sequenceNumber) {
        OrderBookContext context = contextsByInstrumentId.get(instrumentId);
        if (context == null) {
            return OperationResult.IGNORED;
        }

        if (context.getState() != OrderBookState.SYNC_IN_PROGRESS) {
            if (context.getState() == OrderBookState.LIVE) {
                context.setState(OrderBookState.OUT_OF_SYNC);
                return OperationResult.INVALID_STATE;
            }
            return OperationResult.IGNORED;
        }

        if (sequenceNumber != context.getLastSequenceNumber()) {
            context.setState(OrderBookState.OUT_OF_SYNC);
            return OperationResult.SEQUENCE_MISMATCH;
        }

        if (context.getOrderBook().getTotalOrderCount() != context.getExpectedOrderCount()) {
            context.setState(OrderBookState.OUT_OF_SYNC);
            return OperationResult.ORDER_COUNT_MISMATCH;
        }

        context.setState(OrderBookState.LIVE);
        return OperationResult.APPLIED;
    }

    // Incremental updates

    @Override
    public OperationResult addOrder(
        long instrumentId, 
        long sequenceNumber, 
        long orderId, 
        long price, 
        long quantity, 
        Side side
    ) {
        OrderBookContext context = contextsByInstrumentId.get(instrumentId);
        if (context == null) {
            return OperationResult.IGNORED;
        }

        OperationResult rejection = rejectIncrementalUpdate(context, sequenceNumber);
        if (rejection != null) {
            return rejection;
        }

        OperationResult result = context.getOrderBook().addOrder(orderId, price, quantity, side);
        return completeIncrementalUpdate(context, sequenceNumber, result);
    }

    @Override
    public OperationResult modifyOrder(
        long instrumentId, 
        long sequenceNumber, 
        long orderId, 
        long newQuantity
    ) {
        OrderBookContext context = contextsByInstrumentId.get(instrumentId);
        if (context == null) {
            return OperationResult.IGNORED;
        }

        OperationResult rejection = rejectIncrementalUpdate(context, sequenceNumber);
        if (rejection != null) {
            return rejection;
        }

        OperationResult result = context.getOrderBook().modifyOrder(orderId, newQuantity);
        return completeIncrementalUpdate(context, sequenceNumber, result);
    }

    @Override
    public OperationResult deleteOrder(
        long instrumentId,
        long sequenceNumber,
        long orderId
    ) {
        OrderBookContext context = contextsByInstrumentId.get(instrumentId);
        if (context == null) {
            return OperationResult.IGNORED;
        }

        OperationResult rejection = rejectIncrementalUpdate(context, sequenceNumber);
        if (rejection != null) {
            return rejection;
        }

        OperationResult result = context.getOrderBook().deleteOrder(orderId);
        return completeIncrementalUpdate(context, sequenceNumber, result);
    }

    private OperationResult completeIncrementalUpdate(
        OrderBookContext context,
        long sequenceNumber,
        OperationResult result
    ) {
        if (result != OperationResult.APPLIED) {
            context.setState(OrderBookState.OUT_OF_SYNC);
            return result;
        }

        context.setLastSequenceNumber(sequenceNumber);
        return OperationResult.APPLIED;
    }

    private OperationResult rejectIncrementalUpdate(
        OrderBookContext context,
        long sequenceNumber
    ) {
        if (context.getState() == OrderBookState.SYNC_IN_PROGRESS) {
            context.setState(OrderBookState.OUT_OF_SYNC);
            return OperationResult.INVALID_STATE;
        }

        if (context.getState() != OrderBookState.LIVE) {
            return OperationResult.IGNORED;
        }

        long lastSequenceNumber = context.getLastSequenceNumber();

        if (sequenceNumber <= lastSequenceNumber) {
            return OperationResult.IGNORED;
        }

        if (sequenceNumber != lastSequenceNumber + 1) {
            context.setState(OrderBookState.OUT_OF_SYNC);
            return OperationResult.SEQUENCE_MISMATCH;
        }

        return null;
    }
}
