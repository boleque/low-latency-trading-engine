package com.hft.strategy;

import com.hft.orderbook.OrderBookManager;

import java.util.Objects;

public class ImbalanceStrategy implements Strategy {

    private final OrderBookManager orderbookManager;
    private final SignalListener signalListener;
    private final double threshold;

    public ImbalanceStrategy(OrderBookManager orderbookManager, SignalListener signalListener, double threshold) {
        this.orderbookManager = Objects.requireNonNull(orderbookManager, "orderbookManager");
        this.signalListener = Objects.requireNonNull(signalListener, "signalListener");
        this.threshold = threshold;
    }

    @Override
    public void onOrderBookUpdate(long instrumentId) {

    }
}
