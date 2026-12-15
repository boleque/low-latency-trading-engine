package com.hft.tradingengine.orderbook;

import java.util.ArrayDeque;
import java.util.Comparator;
import java.util.NavigableMap;
import java.util.NoSuchElementException;
import java.util.Objects;
import java.util.TreeMap;
import java.util.function.Consumer;

import org.agrona.collections.Long2ObjectHashMap;

public final class TreeOrderBook implements OrderBook {

    private final NavigableMap<Long, PriceLevel> bidsPriceLevelsMap = new TreeMap<>(Comparator.reverseOrder());

    private final NavigableMap<Long, PriceLevel> asksPriceLevelsMap = new TreeMap<>();

    private final Long2ObjectHashMap<Order> ordersById = new Long2ObjectHashMap<>();

    private final ArrayDeque<Order> freeOrders = new ArrayDeque<>();

    private final ArrayDeque<PriceLevel> freePriceLevels = new ArrayDeque<>();

    public TreeOrderBook(int orderCapacity, int priceLevelCapacity) {
        for (int i = 0; i < orderCapacity; i++) {
            freeOrders.push(new Order());
        }
        for (int i = 0; i < priceLevelCapacity; i++) {
            freePriceLevels.push(new PriceLevel());
        }
    }

    @Override
    public long getBestBid() {
        return bidsPriceLevelsMap.isEmpty() ? NULL_PRICE : bidsPriceLevelsMap.firstKey();
    }

    @Override
    public long getBestAsk() {
        return asksPriceLevelsMap.isEmpty() ? NULL_PRICE : asksPriceLevelsMap.firstKey();
    }

    @Override
    public Order getOrder(long orderId) throws NoSuchElementException {
        return requireOrder(orderId);
    }

    @Override
    public PriceLevel getPriceLevel(long price, Side side) throws NoSuchElementException {
        PriceLevel priceLevel = getPriceLevels(side).get(price);
        if (priceLevel == null) {
            throw new NoSuchElementException("Price level for price " + price + " does not exist.");
        }
        return priceLevel;
    }

    @Override
    public long getTotalOrderCount() {
        return ordersById.size();
    }

    @Override
    public void forEachPriceLevel(Side side, Consumer<PriceLevel> consumer) {
        Objects.requireNonNull(consumer, "consumer must not be null");
    }

    @Override
    public OperationResult addOrder(long orderId, long price, long quantity, Side side) {
        NavigableMap<Long, PriceLevel> priceLevels = getPriceLevels(side);

        if (ordersById.containsKey(orderId)) {
            return OperationResult.DUPLICATE_ORDER;
        }

        if (quantity <= 0) {
            return OperationResult.INVALID_QUANTITY;
        }

        PriceLevel priceLevel = priceLevels.get(price);
        if (priceLevel == null) {
            priceLevel = acquirePriceLevel(price);
            priceLevels.put(price, priceLevel);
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

    private Order acquireOrder() {
        Order order = freeOrders.poll();
        return order != null ? order : new Order();
    }

    private PriceLevel acquirePriceLevel(long price) {
        PriceLevel priceLevel = freePriceLevels.poll();
        return (priceLevel != null ? priceLevel : new PriceLevel()).init(price);
    }

    private Order requireOrder(long orderId) {
        Order order = ordersById.get(orderId);
        if (order == null) {
            throw new NoSuchElementException("Order with ID " + orderId + " does not exist.");
        }
        return order;
    }

    private NavigableMap<Long, PriceLevel> getPriceLevels(Side side) {
        if (side == null) {
            throw new IllegalArgumentException("Order side must not be null.");
        }

        switch (side) {
            case BID:
                return bidsPriceLevelsMap;
            case ASK:
                return asksPriceLevelsMap;
            default:
                throw new IllegalArgumentException("Invalid side: " + side);
        }
    }
}
