package com.hft.tradingengine.orderbook;

import java.util.ArrayDeque;

import org.agrona.collections.Long2ObjectHashMap;

public final class OnHeapOrderBook implements OrderBook {

    private final PriceLevels bids;

    private final PriceLevels asks;

    private final Long2ObjectHashMap<Order> ordersById = new Long2ObjectHashMap<>();

    private final ArrayDeque<Order> freeOrders = new ArrayDeque<>();

    private final ArrayDeque<PriceLevel> freePriceLevels = new ArrayDeque<>();

    public OnHeapOrderBook(int orderCapacity, int priceLevelCapacity, int linearSearchLevels) {
        bids = new PriceLevels(Side.BID, priceLevelCapacity, linearSearchLevels);
        asks = new PriceLevels(Side.ASK, priceLevelCapacity, linearSearchLevels);
        for (int i = 0; i < orderCapacity; i++) {
            freeOrders.push(new Order());
        }
        for (int i = 0; i < priceLevelCapacity; i++) {
            freePriceLevels.push(new PriceLevel());
        }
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
        return getPriceLevels(side).size();
    }

    @Override
    public long getLevelPrice(Side side, int level) {
        PriceLevel priceLevel = getPriceLevels(side).get(level);
        return priceLevel != null ? priceLevel.price : NULL_PRICE;
    }

    @Override
    public long getLevelQuantity(Side side, int level) {
        PriceLevel priceLevel = getPriceLevels(side).get(level);
        return priceLevel != null ? priceLevel.quantity : 0;
    }

    @Override
    public int getLevelOrderCount(Side side, int level) {
        PriceLevel priceLevel = getPriceLevels(side).get(level);
        return priceLevel != null ? priceLevel.orderCount : 0;
    }

    @Override
    public boolean containsOrder(long orderId) {
        return ordersById.containsKey(orderId);
    }

    @Override
    public long getOrderPrice(long orderId) {
        Order order = ordersById.get(orderId);
        return order != null ? order.getPrice() : NULL_PRICE;
    }

    @Override
    public long getOrderQuantity(long orderId) {
        Order order = ordersById.get(orderId);
        return order != null ? order.quantity : 0;
    }

    @Override
    public Side getOrderSide(long orderId) {
        Order order = ordersById.get(orderId);
        return order != null ? order.getSide() : null;
    }

    @Override
    public long getTotalOrderCount() {
        return ordersById.size();
    }

    @Override
    public OperationResult addOrder(long orderId, long price, long quantity, Side side) {
        if (side == null) {
            return OperationResult.INVALID_SIDE;
        }

        PriceLevels priceLevels = getPriceLevels(side);

        if (ordersById.containsKey(orderId)) {
            return OperationResult.DUPLICATE_ORDER;
        }

        if (quantity <= 0) {
            return OperationResult.INVALID_QUANTITY;
        }

        if (price == NULL_PRICE) {
            return OperationResult.INVALID_PRICE;
        }

        PriceLevel priceLevel = priceLevels.find(price);
        if (priceLevel == null) {
            priceLevel = acquirePriceLevel(price);
            priceLevels.insert(priceLevel);
        }
        priceLevel.quantity += quantity;
        priceLevel.orderCount++;

        ordersById.put(orderId, acquireOrder().init(orderId, side, priceLevel, quantity));
        return OperationResult.APPLIED;
    }

    @Override
    public OperationResult modifyOrder(long orderId, long newQuantity) {
        if (newQuantity <= 0) {
            return OperationResult.INVALID_QUANTITY;
        }

        Order order = ordersById.get(orderId);
        if (order == null) {
            return OperationResult.UNKNOWN_ORDER;
        }

        order.level.quantity += newQuantity - order.quantity;
        order.quantity = newQuantity;
        return OperationResult.APPLIED;
    }

    @Override
    public OperationResult deleteOrder(long orderId) {
        Order order = ordersById.remove(orderId);
        if (order == null) {
            return OperationResult.UNKNOWN_ORDER;
        }

        PriceLevel priceLevel = order.level;
        if (priceLevel.orderCount == 1) {
            getPriceLevels(order.getSide()).remove(priceLevel.price);
            freePriceLevels.push(priceLevel);
        } else {
            priceLevel.quantity -= order.quantity;
            priceLevel.orderCount--;
        }
        freeOrders.push(order);
        return OperationResult.APPLIED;
    }

    @Override
    public void clear() {
        for (Order order : ordersById.values()) {
            freeOrders.push(order);
        }
        ordersById.clear();
        releasePriceLevels(bids);
        releasePriceLevels(asks);
    }

    private void releasePriceLevels(PriceLevels priceLevels) {
        for (int level = 0; level < priceLevels.size(); level++) {
            freePriceLevels.push(priceLevels.get(level));
        }
        priceLevels.clear();
    }

    private Order acquireOrder() {
        Order order = freeOrders.poll();
        return order != null ? order : new Order();
    }

    private PriceLevel acquirePriceLevel(long price) {
        PriceLevel priceLevel = freePriceLevels.poll();
        return (priceLevel != null ? priceLevel : new PriceLevel()).init(price);
    }

    private PriceLevels getPriceLevels(Side side) {
        if (side == null) {
            throw new IllegalArgumentException("Order side must not be null.");
        }

        switch (side) {
            case BID:
                return bids;
            case ASK:
                return asks;
            default:
                throw new IllegalArgumentException("Invalid side: " + side);
        }
    }
}
