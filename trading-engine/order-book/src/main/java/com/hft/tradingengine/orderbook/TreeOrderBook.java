package com.hft.tradingengine.orderbook;

import java.util.Comparator;
import java.util.NavigableMap;
import java.util.NoSuchElementException;
import java.util.Objects;
import java.util.TreeMap;
import java.util.function.Consumer;

import org.agrona.collections.Long2ObjectHashMap;

import com.hft.tradingengine.orderbook.model.Order;
import com.hft.tradingengine.orderbook.model.PriceLevel;
import com.hft.tradingengine.orderbook.model.Side;

public final class TreeOrderBook implements OrderBook {

    private final NavigableMap<Long, PriceLevel> bidsPriceLevelsMap = new TreeMap<>(Comparator.reverseOrder());

    private final NavigableMap<Long, PriceLevel> asksPriceLevelsMap = new TreeMap<>();

    private final Long2ObjectHashMap<OrderEntry> ordersById = new Long2ObjectHashMap<>();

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
        OrderEntry entry = requireOrder(orderId);
        return new Order(entry.orderId, entry.level.getPrice(), entry.side, entry.quantity);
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
            priceLevel = new PriceLevel(price, quantity, 1);
            priceLevels.put(price, priceLevel);
        } else {
            priceLevel.setQuantity(priceLevel.getQuantity() + quantity);
            priceLevel.setOrderCount(priceLevel.getOrderCount() + 1);
        }

        ordersById.put(orderId, new OrderEntry(orderId, side, priceLevel, quantity));
    }

    @Override
    public void modifyOrder(long orderId, long newQuantity) {
        if (newQuantity <= 0) {
            throw new IllegalArgumentException("New quantity must be greater than zero.");
        }

        OrderEntry entry = requireOrder(orderId);
        PriceLevel priceLevel = entry.level;
        priceLevel.setQuantity(priceLevel.getQuantity() - entry.quantity + newQuantity);
        entry.quantity = newQuantity;
    }

    @Override
    public void deleteOrder(long orderId) {
        OrderEntry entry = ordersById.remove(orderId);
        if (entry == null) {
            throw orderNotFound(orderId);
        }

        PriceLevel priceLevel = entry.level;
        int remainingOrders = priceLevel.getOrderCount() - 1;
        if (remainingOrders == 0) {
            getPriceLevels(entry.side).remove(priceLevel.getPrice());
        } else {
            priceLevel.setQuantity(priceLevel.getQuantity() - entry.quantity);
            priceLevel.setOrderCount(remainingOrders);
        }
    }

    private OrderEntry requireOrder(long orderId) {
        OrderEntry entry = ordersById.get(orderId);
        if (entry == null) {
            throw orderNotFound(orderId);
        }
        return entry;
    }

    private static NoSuchElementException orderNotFound(long orderId) {
        return new NoSuchElementException("Order with ID " + orderId + " does not exist.");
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

    /**
     * Internal order record with a direct reference to its price level.
     */
    private static final class OrderEntry {
        private final long orderId;
        private final Side side;
        private final PriceLevel level;
        private long quantity;

        private OrderEntry(long orderId, Side side, PriceLevel level, long quantity) {
            this.orderId = orderId;
            this.side = side;
            this.level = level;
            this.quantity = quantity;
        }
    }
}
