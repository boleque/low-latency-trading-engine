package com.hft.strategy;

import com.hft.orderbook.OrderBookManager;

import java.util.Objects;

public class ImbalanceStrategy implements Strategy {

    private final OrderBookManager orderbookManager;
    private final SignalListener signalListener;

    public ImbalanceStrategy(OrderBookManager orderbookManager, SignalListener signalListener) {
        this.orderbookManager = Objects.requireNonNull(orderbookManager, "orderbookManager");
        this.signalListener = Objects.requireNonNull(signalListener, "signalListener");
    }

    @Override
    public void onOrderBookUpdate(long instrumentId) {

    }
}
