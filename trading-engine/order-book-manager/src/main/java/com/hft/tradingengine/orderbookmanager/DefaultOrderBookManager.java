package com.hft.tradingengine.orderbookmanager;

import org.agrona.collections.Long2ObjectHashMap;

import com.hft.tradingengine.orderbook.OrderBook;
import com.hft.tradingengine.orderbookmanager.model.OrderBookContext;
import com.hft.tradingengine.orderbookmanager.model.OrderBookState;

import lombok.RequiredArgsConstructor;
import com.hft.tradingengine.orderbook.model.Side;


@RequiredArgsConstructor
public class DefaultOrderBookManager implements OrderBookManager {

    private final OrderBookFactory orderBookFactory;

    private final Long2ObjectHashMap<OrderBookContext> contextsByInstrumentId;

    @Override
    public void startSnapshotSync(
        long instrumentId, 
        long sequenceNumber, 
        long expectedOrderCount
    ) {
        if (expectedOrderCount < 0) {
            throw new IllegalArgumentException("Invalid order count");
        }

        OrderBookContext context = OrderBookContext.builder()
            .orderBook(orderBookFactory.create())
            .state(OrderBookState.SYNC_IN_PROGRESS)
            .lastSequenceNumber(sequenceNumber)
            .expectedOrderCount(expectedOrderCount)
            .build();

        contextsByInstrumentId.put(instrumentId, context);
    }

    @Override
    public void addSnapshot(
        long instrumentId, 
        long orderId, 
        long price, 
        long quantity, 
        Side side
    ) {
        OrderBookContext context = contextsByInstrumentId.get(instrumentId);
        if (context == null) {
            return;
        }

        if (context.getState() != OrderBookState.SYNC_IN_PROGRESS) {
            if (context.getState() == OrderBookState.LIVE) {
                context.setState(OrderBookState.OUT_OF_SYNC);
            }
            return;
        }

        try {
            OrderBook orderBook = context.getOrderBook();
            orderBook.addOrder(orderId, price, quantity, side);
        } catch (RuntimeException e) {
            context.setState(OrderBookState.OUT_OF_SYNC);
            throw e;
        }
    }

    @Override
    public void endSnapshotSync(long instrumentId, long sequenceNumber) {
        OrderBookContext context = contextsByInstrumentId.get(instrumentId);
        if (context == null) {
            return;
        }

        if (context.getState() != OrderBookState.SYNC_IN_PROGRESS) {
            if (context.getState() == OrderBookState.LIVE) {
                context.setState(OrderBookState.OUT_OF_SYNC);
            }
            return;
        }

        if (sequenceNumber != context.getLastSequenceNumber()) {
            context.setState(OrderBookState.OUT_OF_SYNC);
            return;
        }

        if (context.getOrderBook().getTotalOrderCount() != context.getExpectedOrderCount()) {
            context.setState(OrderBookState.OUT_OF_SYNC);
            return;
        }

        context.setState(OrderBookState.LIVE);
    }

    // Incremental updates

    @Override
    public void addOrder(
        long instrumentId, 
        long sequenceNumber, 
        long orderId, 
        long price, 
        long quantity, 
        Side side
    ) {
        OrderBookContext context = contextsByInstrumentId.get(instrumentId);
        if (context == null) {
            return;
        }

        if (!canApplyIncrementalUpdate(context, sequenceNumber)) {
            return;
        }

        try {
            OrderBook orderBook = context.getOrderBook();
            orderBook.addOrder(orderId, price, quantity, side);
            context.setLastSequenceNumber(sequenceNumber);
        } catch (RuntimeException e) {
            context.setState(OrderBookState.OUT_OF_SYNC);
            throw e;
        }
    }

    @Override
    public void modifyOrder(
        long instrumentId, 
        long sequenceNumber, 
        long orderId, 
        long newQuantity
    ) {
        OrderBookContext context = contextsByInstrumentId.get(instrumentId);
        if (context == null) {
            return;
        }

        if (!canApplyIncrementalUpdate(context, sequenceNumber)) {
            return;
        }

        try {
            OrderBook orderBook = context.getOrderBook();
            orderBook.modifyOrder(orderId, newQuantity);
            context.setLastSequenceNumber(sequenceNumber);
        } catch (RuntimeException e) {
            context.setState(OrderBookState.OUT_OF_SYNC);
            throw e;
        }

    }

    @Override
    public void deleteOrder(
        long instrumentId,
        long sequenceNumber,
        long orderId
    ) {
        OrderBookContext context = contextsByInstrumentId.get(instrumentId);
        if (context == null) {
            return;
        }

        if (!canApplyIncrementalUpdate(context, sequenceNumber)) {
            return;
        }

        try {
            OrderBook orderBook = context.getOrderBook();
            orderBook.deleteOrder(orderId);
            context.setLastSequenceNumber(sequenceNumber);
        } catch (RuntimeException e) {
            context.setState(OrderBookState.OUT_OF_SYNC);
            throw e;
        }
    }

    private boolean canApplyIncrementalUpdate(
        OrderBookContext context,
        long sequenceNumber
    ) {
        if (context.getState() == OrderBookState.SYNC_IN_PROGRESS) {
            context.setState(OrderBookState.OUT_OF_SYNC);
            return false;
        }

        if (context.getState() != OrderBookState.LIVE) {
            return false;
        }

        long lastSequenceNumber = context.getLastSequenceNumber();

        if (sequenceNumber <= lastSequenceNumber) {
            return false;
        }

        if (sequenceNumber != lastSequenceNumber + 1) {
            context.setState(OrderBookState.OUT_OF_SYNC);
            return false;
        }

        return true;
    }
}
