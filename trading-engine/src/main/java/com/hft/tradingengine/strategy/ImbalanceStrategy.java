package com.hft.tradingengine.strategy;

import com.hft.tradingengine.orderbook.OrderBookManager;
import com.hft.tradingengine.orderbook.Side;

import java.util.Objects;

public class ImbalanceStrategy implements Strategy {

    private final OrderBookManager orderbookManager;
    private final SignalListener signalListener;
    private final double threshold;

    public ImbalanceStrategy(OrderBookManager orderbookManager, SignalListener signalListener, double threshold) {
        this.orderbookManager = Objects.requireNonNull(orderbookManager, "orderbookManager");
        this.signalListener = Objects.requireNonNull(signalListener, "signalListener");
        if (!(threshold >= 0 && threshold < 1)) {
            throw new IllegalArgumentException("threshold must be in [0, 1): " + threshold);
        }
        this.threshold = threshold;
    }

    @Override
    public void onOrderBookUpdate(long instrumentId) {
        long bidQuantity = orderbookManager.getLevelQuantity(instrumentId, Side.BID, 0);
        long askQuantity = orderbookManager.getLevelQuantity(instrumentId, Side.ASK, 0);
        if (bidQuantity == 0 || askQuantity == 0) {
            return;
        }

        double imbalance = (double) (bidQuantity - askQuantity) / (bidQuantity + askQuantity);
        if (imbalance > threshold) {
            signal(instrumentId, Direction.BUY, imbalance);
        } else if (imbalance < -threshold) {
            signal(instrumentId, Direction.SELL, imbalance);
        }
    }

    private void signal(long instrumentId, Direction direction, double strength) {
        long bestBidPrice = orderbookManager.getLevelPrice(instrumentId, Side.BID, 0);
        long bestAskPrice = orderbookManager.getLevelPrice(instrumentId, Side.ASK, 0);
        signalListener.onSignal(instrumentId, direction, strength, bestBidPrice, bestAskPrice);
    }
}
