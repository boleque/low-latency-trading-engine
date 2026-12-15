package com.hft.tradingengine.orderbook;

import java.util.Comparator;
import java.util.HashMap;
import java.util.Map;
import java.util.NavigableMap;
import java.util.NoSuchElementException;
import java.util.Objects;
import java.util.TreeMap;
import java.util.function.Consumer;

import com.hft.tradingengine.orderbook.model.Order;
import com.hft.tradingengine.orderbook.model.PriceLevel;
import com.hft.tradingengine.orderbook.model.Side;

public final class TreeOrderBook implements OrderBook {

    private final NavigableMap<Long, PriceLevel> bidsPriceLevelsMap = new TreeMap<>(Comparator.reverseOrder());

    private final NavigableMap<Long, PriceLevel> asksPriceLevelsMap = new TreeMap<>();

    private final Map<Long, Order> ordersById = new HashMap<>();

    @Override
    public long getBestBid() {
        return bidsPriceLevelsMap.isEmpty() ? 0L : bidsPriceLevelsMap.firstKey();
    }

    @Override
    public long getBestAsk() {
        return asksPriceLevelsMap.isEmpty() ? 0L : asksPriceLevelsMap.firstKey();
    }

    @Override
    public Order getOrder(long orderId) throws NoSuchElementException {
        Order order = requireOrder(orderId);
        return new Order(order.getOrderId(), order.getPrice(), order.getSide(), order.getQuantity());
    }

    @Override
    public PriceLevel getPriceLevel(long price, Side side) throws NoSuchElementException {
        PriceLevel priceLevel = getPriceLevels(side).get(price);
        if (priceLevel == null) {
            throw new NoSuchElementException("Price level for price " + price + " does not exist.");
        }

        return new PriceLevel(priceLevel.getPrice(), priceLevel.getQuantity(), priceLevel.getOrderCount());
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
    public void addOrder(long orderId, long price, long quantity, Side side) {
        NavigableMap<Long, PriceLevel> priceLevels = getPriceLevels(side);

        if (ordersById.containsKey(orderId)) {
            throw new IllegalArgumentException("Order with ID " + orderId + " already exists.");
        }

        if (quantity <= 0) {
            throw new IllegalArgumentException("Quantity must be greater than zero.");
        }

        PriceLevel priceLevel = priceLevels.get(price);
        if (priceLevel == null) {
            priceLevels.put(price, new PriceLevel(price, quantity, 1));
        } else {
            priceLevel.setQuantity(priceLevel.getQuantity() + quantity);
            priceLevel.setOrderCount(priceLevel.getOrderCount() + 1);
        }

        ordersById.put(orderId, new Order(orderId, price, side, quantity));
    }

    @Override
    public void modifyOrder(long orderId, long newQuantity) {
        if (newQuantity <= 0) {
            throw new IllegalArgumentException("New quantity must be greater than zero.");
        }

        Order order = requireOrder(orderId);
        PriceLevel priceLevel = requirePriceLevelForOrder(order);

        long oldQuantity = order.getQuantity();
        priceLevel.setQuantity(priceLevel.getQuantity() - oldQuantity + newQuantity);
        order.setQuantity(newQuantity);
    }

    @Override
    public void deleteOrder(long orderId) {
        Order order = requireOrder(orderId);
        PriceLevel priceLevel = requirePriceLevelForOrder(order);

        NavigableMap<Long, PriceLevel> priceLevels = getPriceLevels(order.getSide());
        int remainingOrders = priceLevel.getOrderCount() - 1;
        if (remainingOrders == 0) {
            priceLevels.remove(order.getPrice());
        } else {
            priceLevel.setQuantity(priceLevel.getQuantity() - order.getQuantity());
            priceLevel.setOrderCount(remainingOrders);
        }
        ordersById.remove(orderId);
    }

    private Order requireOrder(long orderId) {
        Order order = ordersById.get(orderId);
        if (order == null) {
            throw new NoSuchElementException("Order with ID " + orderId + " does not exist.");
        }
        return order;
    }

    private PriceLevel requirePriceLevelForOrder(Order order) {
        PriceLevel priceLevel = getPriceLevels(order.getSide()).get(order.getPrice());
        if (priceLevel == null) {
            throw new IllegalStateException("Price level not found for existing order.");
        }
        return priceLevel;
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
