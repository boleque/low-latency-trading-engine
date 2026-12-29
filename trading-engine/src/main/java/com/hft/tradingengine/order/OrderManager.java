package com.hft.tradingengine.order;

import java.util.Objects;

import com.hft.order.sbe.Side;
import org.agrona.collections.Long2ObjectHashMap;
import org.agrona.concurrent.EpochClock;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import com.hft.order.OrderCommandPublisher;
import com.hft.transport.SendResult;
import com.hft.tradingengine.metrics.EngineMetrics;
import com.hft.tradingengine.strategy.Direction;
import com.hft.tradingengine.strategy.SignalListener;

/**
 * Turns strategy signals into orders and tracks the result per instrument.
 * <p>
 * Long-only with one order at a time per instrument: buys a fixed quantity when flat, sells the whole position
 * when holding. Orders are passive and post-only: a buy at the best bid, a sell at the best ask.
 * Position changes only on fills reported by the exchange.
 * <p>
 */
public final class OrderManager implements SignalListener {

    private static final Logger LOGGER = LoggerFactory.getLogger(OrderManager.class);

    private final OrderCommandPublisher orderCommandPublisher;
    private final Long2ObjectHashMap<InstrumentState> statesByInstrumentId = new Long2ObjectHashMap<>();
    private final long orderQuantity;
    private final EngineMetrics metrics;
    private long nextClientOrderId;

    public OrderManager(
            OrderCommandPublisher orderCommandPublisher,
            long[] instrumentIds,
            long orderQuantity,
            EpochClock clock,
            EngineMetrics metrics) {
        this.orderCommandPublisher = Objects.requireNonNull(orderCommandPublisher, "orderCommandPublisher");
        for (long instrumentId : instrumentIds) {
            statesByInstrumentId.put(instrumentId, new InstrumentState(instrumentId));
        }
        this.orderQuantity = orderQuantity;
        this.metrics = Objects.requireNonNull(metrics, "metrics");
        nextClientOrderId = clock.time();
    }

    /**
     * Decides whether the signal results in a new order:
     * <ul>
     *     <li>BUY and no position: buy {@code orderQuantity} at the best bid;</li>
     *     <li>SELL and a position is held: sell the whole position at the best ask;</li>
     * </ul>
     */
    @Override
    public void onSignal(long instrumentId, Direction direction, double strength, long bidPrice, long askPrice) {
        InstrumentState instrumentState = statesByInstrumentId.get(instrumentId);
        if (instrumentState == null) {
            return;
        }
        metrics.signal(instrumentId, direction);
        if (instrumentState.orderState != OrderState.NONE) {
            return;
        }
        Side side;
        long price;
        long quantity;
        if (direction == Direction.BUY && instrumentState.position == 0) {
            side = Side.BUY;
            price = bidPrice;
            quantity = orderQuantity;
        } else if (direction == Direction.SELL && instrumentState.position > 0) {
            side = Side.SELL;
            price = askPrice;
            quantity = instrumentState.position;
        } else {
            return;
        }

        long clientOrderId = nextClientOrderId();
        SendResult result = orderCommandPublisher.publishNewOrder(clientOrderId, instrumentId, side, price, quantity, true);
        LOGGER.info("New order cid={} instrumentId={} side={} price={} quantity={} strength={} result={}",
                clientOrderId, instrumentId, side, price, quantity, strength, result);
        if (result != SendResult.ACCEPTED) {
            return;
        }
        instrumentState.clientOrderId = clientOrderId;
        instrumentState.side = side;
        instrumentState.price = price;
        instrumentState.quantity = quantity;
        instrumentState.orderState = OrderState.PENDING_NEW;
    }

    private long nextClientOrderId() {
        return nextClientOrderId++;
    }
}
