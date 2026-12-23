package com.hft.tradingengine.strategy;

/**
 * Receives trading signals from strategies.
 * Called on the market data thread right after the order book of the instrument was updated and is live.
 */
public interface SignalListener {

    /**
     * A strategy expects the price of the instrument to move in the given direction.
     *
     * @param instrumentId internal id of the instrument the signal is about
     * @param direction    {@link Direction#BUY} if the price is expected to rise, {@link Direction#SELL} if to fall
     * @param strength     how strong the signal is, as computed by the strategy; for the imbalance strategy it is
     *                     the imbalance at the best level in [-1, 1], positive for BUY and negative for SELL
     * @param bestBidPrice best bid price at the moment of the signal, scaled by 10^8
     * @param bestAskPrice best ask price at the moment of the signal, scaled by 10^8
     */
    void onSignal(long instrumentId, Direction direction, double strength, long bestBidPrice, long bestAskPrice);
}
