package com.hft.tradingengine.orderbook;

import java.util.Comparator;
import java.util.NavigableMap;
import java.util.NoSuchElementException;
import java.util.Objects;
import java.util.TreeMap;
import java.util.function.Consumer;

import org.agrona.collections.Long2ObjectHashMap;

import com.hft.tradingengine.orderbook.model.OrderView;
import com.hft.tradingengine.orderbook.model.PriceLevelView;
import com.hft.tradingengine.orderbook.model.Side;

public final class TreeOrderBook implements OrderBook {

    private final NavigableMap<Long, PriceLevelEntry> bidsPriceLevelsMap = new TreeMap<>(Comparator.reverseOrder());

    private final NavigableMap<Long, PriceLevelEntry> asksPriceLevelsMap = new TreeMap<>();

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
    public OrderView getOrder(long orderId) throws NoSuchElementException {
        return requireOrder(orderId);
    }

    @Override
    public PriceLevelView getPriceLevel(long price, Side side) throws NoSuchElementException {
        PriceLevelEntry priceLevel = getPriceLevels(side).get(price);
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
    public void forEachPriceLevel(Side side, Consumer<PriceLevelView> consumer) {
        Objects.requireNonNull(consumer, "consumer must not be null");
    }

    @Override
    public void addOrder(long orderId, long price, long quantity, Side side) {
        NavigableMap<Long, PriceLevelEntry> priceLevels = getPriceLevels(side);

        if (ordersById.containsKey(orderId)) {
            throw new IllegalArgumentException("Order with ID " + orderId + " already exists.");
        }

        if (quantity <= 0) {
            throw new IllegalArgumentException("Quantity must be greater than zero.");
        }

        PriceLevelEntry priceLevel = priceLevels.get(price);
        if (priceLevel == null) {
            priceLevel = new PriceLevelEntry(price, quantity, 1);
            priceLevels.put(price, priceLevel);
        } else {
            priceLevel.quantity += quantity;
            priceLevel.orderCount++;
        }

        ordersById.put(orderId, new OrderEntry(orderId, side, priceLevel, quantity));
    }

    @Override
    public void modifyOrder(long orderId, long newQuantity) {
        if (newQuantity <= 0) {
            throw new IllegalArgumentException("New quantity must be greater than zero.");
        }

        OrderEntry entry = requireOrder(orderId);
        entry.level.quantity += newQuantity - entry.quantity;
        entry.quantity = newQuantity;
    }

    @Override
    public void deleteOrder(long orderId) {
        OrderEntry entry = ordersById.remove(orderId);
        if (entry == null) {
            throw orderNotFound(orderId);
        }

        PriceLevelEntry priceLevel = entry.level;
        if (priceLevel.orderCount == 1) {
            getPriceLevels(entry.side).remove(priceLevel.price);
        } else {
            priceLevel.quantity -= entry.quantity;
            priceLevel.orderCount--;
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

    private NavigableMap<Long, PriceLevelEntry> getPriceLevels(Side side) {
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
    private static final class OrderEntry implements OrderView {
        private final long orderId;
        private final Side side;
        private final PriceLevelEntry level;
        private long quantity;

        private OrderEntry(long orderId, Side side, PriceLevelEntry level, long quantity) {
            this.orderId = orderId;
            this.side = side;
            this.level = level;
            this.quantity = quantity;
        }

        @Override
        public long getOrderId() {
            return orderId;
        }

        @Override
        public long getPrice() {
            return level.price;
        }

        @Override
        public Side getSide() {
            return side;
        }

        @Override
        public long getQuantity() {
            return quantity;
        }
    }

    private static final class PriceLevelEntry implements PriceLevelView {
        private final long price;
        private long quantity;
        private int orderCount;

        private PriceLevelEntry(long price, long quantity, int orderCount) {
            this.price = price;
            this.quantity = quantity;
            this.orderCount = orderCount;
        }

        @Override
        public long getPrice() {
            return price;
        }

        @Override
        public long getQuantity() {
            return quantity;
        }

        @Override
        public int getOrderCount() {
            return orderCount;
        }
    }
}
