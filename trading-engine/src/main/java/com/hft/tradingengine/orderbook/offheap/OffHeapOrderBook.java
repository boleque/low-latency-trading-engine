package com.hft.tradingengine.orderbook.offheap;

import com.hft.tradingengine.orderbook.OperationResult;
import com.hft.tradingengine.orderbook.OrderBook;
import com.hft.tradingengine.orderbook.Side;

/**
 * Order book in off-heap memory: there are no objects per order or per price level.
 * <pre>
 * orderId -> {@link OrderTable} -> levelSlot -> {@link PriceLevelTable} <- slot <- {@link PriceLevelIndex} <- price
 * </pre>
 *
 * <p>The capacity is fixed so far: an order that does not fit causes {@link IllegalStateException}.
 */
public final class OffHeapOrderBook implements OrderBook {

    private final OrderTable orders;

    /** Levels of both sides. */
    private final PriceLevelTable levels;

    private final PriceLevelIndex bids;

    private final PriceLevelIndex asks;

    public OffHeapOrderBook(int orderCapacity, int priceLevelCapacity, int linearSearchLevels) {
        orders = new OrderTable(orderCapacity);
        levels = new PriceLevelTable(priceLevelCapacity);
        bids = new PriceLevelIndex(Side.BID, priceLevelCapacity, linearSearchLevels);
        asks = new PriceLevelIndex(Side.ASK, priceLevelCapacity, linearSearchLevels);
    }

    @Override
    public long getBestBid() {
        return bids.bestPrice();
    }

    @Override
    public long getBestAsk() {
        return asks.bestPrice();
    }

    @Override
    public int getDepth(Side side) {
        return index(side).size();
    }

    @Override
    public long getLevelPrice(Side side, int level) {
        int slot = index(side).slot(level);
        return slot != PriceLevelTable.NULL_SLOT ? levels.price(slot) : NULL_PRICE;
    }

    @Override
    public long getLevelQuantity(Side side, int level) {
        int slot = index(side).slot(level);
        return slot != PriceLevelTable.NULL_SLOT ? levels.quantity(slot) : 0;
    }

    @Override
    public int getLevelOrderCount(Side side, int level) {
        int slot = index(side).slot(level);
        return slot != PriceLevelTable.NULL_SLOT ? levels.orderCount(slot) : 0;
    }

    @Override
    public boolean containsOrder(long orderId) {
        return orders.find(orderId) != OrderTable.NOT_FOUND;
    }

    @Override
    public long getOrderPrice(long orderId) {
        int cell = orders.find(orderId);
        return cell != OrderTable.NOT_FOUND ? levels.price(orders.levelSlot(cell)) : NULL_PRICE;
    }

    @Override
    public long getOrderQuantity(long orderId) {
        int cell = orders.find(orderId);
        return cell != OrderTable.NOT_FOUND ? orders.quantity(cell) : 0;
    }

    @Override
    public Side getOrderSide(long orderId) {
        int cell = orders.find(orderId);
        return cell != OrderTable.NOT_FOUND ? levels.side(orders.levelSlot(cell)) : null;
    }

    @Override
    public long getTotalOrderCount() {
        return orders.size();
    }

    @Override
    public OperationResult addOrder(long orderId, long price, long quantity, Side side) {
        if (side == null) {
            return OperationResult.INVALID_SIDE;
        }

        if (orders.find(orderId) != OrderTable.NOT_FOUND) {
            return OperationResult.DUPLICATE_ORDER;
        }

        if (quantity <= 0) {
            return OperationResult.INVALID_QUANTITY;
        }

        if (price == NULL_PRICE) {
            return OperationResult.INVALID_PRICE;
        }

        int levelSlot = index(side).findOrInsert(price, levels);
        levels.addQuantity(levelSlot, quantity);
        levels.addOrderCount(levelSlot, 1);
        orders.insert(orderId, quantity, levelSlot);
        return OperationResult.APPLIED;
    }

    @Override
    public OperationResult modifyOrder(long orderId, long newQuantity) {
        if (newQuantity <= 0) {
            return OperationResult.INVALID_QUANTITY;
        }

        int cell = orders.find(orderId);
        if (cell == OrderTable.NOT_FOUND) {
            return OperationResult.UNKNOWN_ORDER;
        }

        levels.addQuantity(orders.levelSlot(cell), newQuantity - orders.quantity(cell));
        orders.setQuantity(cell, newQuantity);
        return OperationResult.APPLIED;
    }

    @Override
    public OperationResult deleteOrder(long orderId) {
        int cell = orders.find(orderId);
        if (cell == OrderTable.NOT_FOUND) {
            return OperationResult.UNKNOWN_ORDER;
        }

        // read before the removal: another order may be moved to this cell
        int levelSlot = orders.levelSlot(cell);
        long quantity = orders.quantity(cell);
        orders.remove(cell);

        if (levels.orderCount(levelSlot) == 1) {
            index(levels.side(levelSlot)).remove(levels.price(levelSlot));
            levels.release(levelSlot);
        } else {
            levels.addQuantity(levelSlot, -quantity);
            levels.addOrderCount(levelSlot, -1);
        }
        return OperationResult.APPLIED;
    }

    @Override
    public void clear() {
        orders.clear();
        levels.clear();
        bids.clear();
        asks.clear();
    }

    private PriceLevelIndex index(Side side) {
        if (side == null) {
            throw new IllegalArgumentException("Order side must not be null.");
        }
        return side == Side.BID ? bids : asks;
    }
}
