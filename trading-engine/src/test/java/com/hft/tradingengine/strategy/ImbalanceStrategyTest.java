package com.hft.tradingengine.strategy;

import java.util.ArrayList;
import java.util.List;

import org.agrona.collections.Long2ObjectHashMap;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

import com.hft.tradingengine.orderbook.DefaultOrderBookManager;
import com.hft.tradingengine.orderbook.OrderBookManager;
import com.hft.tradingengine.orderbook.Side;
import com.hft.tradingengine.orderbook.onheap.OnHeapOrderBook;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

public class ImbalanceStrategyTest {

    private static final long INSTRUMENT_ID = 7L;
    private static final long SEQUENCE_NUMBER = 1L;
    private static final double THRESHOLD = 0.6;
    private static final long BID_PRICE = 100L;
    private static final long ASK_PRICE = 101L;

    private final OrderBookManager orderBookManager = new DefaultOrderBookManager(
            () -> new OnHeapOrderBook(16, 16, 8), new Long2ObjectHashMap<>());
    private final List<Signal> signals = new ArrayList<>();
    private final ImbalanceStrategy strategy = new ImbalanceStrategy(
            orderBookManager,
            (instrumentId, direction, strength, bidPrice, askPrice) ->
                    signals.add(new Signal(instrumentId, direction, strength, bidPrice, askPrice)),
            THRESHOLD);

    @ParameterizedTest
    @ValueSource(doubles = {-0.1, 1.0, 1.5, Double.NaN})
    void shouldRejectThresholdOutsideRange(double threshold) {
        assertThrows(IllegalArgumentException.class,
                () -> new ImbalanceStrategy(orderBookManager, (instrumentId, direction, strength, bidPrice, askPrice) -> { }, threshold));
    }

    @Test
    void shouldSignalBuyWhenBidSideDominates() {
        liveBook(900, 100);

        strategy.onOrderBookUpdate(INSTRUMENT_ID);

        assertEquals(List.of(new Signal(INSTRUMENT_ID, Direction.BUY, 0.8, BID_PRICE, ASK_PRICE)), signals);
    }

    @Test
    void shouldSignalSellWhenAskSideDominates() {
        liveBook(100, 900);

        strategy.onOrderBookUpdate(INSTRUMENT_ID);

        assertEquals(List.of(new Signal(INSTRUMENT_ID, Direction.SELL, -0.8, BID_PRICE, ASK_PRICE)), signals);
    }

    @Test
    void shouldNotSignalWhenImbalanceIsWithinThreshold() {
        liveBook(500, 500);

        strategy.onOrderBookUpdate(INSTRUMENT_ID);

        assertTrue(signals.isEmpty());
    }

    @Test
    void shouldNotSignalWhenImbalanceEqualsThreshold() {
        liveBook(800, 200);

        strategy.onOrderBookUpdate(INSTRUMENT_ID);

        assertTrue(signals.isEmpty());
    }

    @Test
    void shouldNotSignalWhenOneSideIsEmpty() {
        liveBook(900, 0);

        strategy.onOrderBookUpdate(INSTRUMENT_ID);

        assertTrue(signals.isEmpty());
    }

    @Test
    void shouldNotSignalForUnknownInstrument() {
        strategy.onOrderBookUpdate(INSTRUMENT_ID);

        assertTrue(signals.isEmpty());
    }

    private void liveBook(long bidQuantity, long askQuantity) {
        long orderCount = (bidQuantity > 0 ? 1 : 0) + (askQuantity > 0 ? 1 : 0);
        orderBookManager.startSnapshotSync(INSTRUMENT_ID, SEQUENCE_NUMBER, orderCount);
        if (bidQuantity > 0) {
            orderBookManager.addSnapshot(INSTRUMENT_ID, 1L, BID_PRICE, bidQuantity, Side.BID);
        }
        if (askQuantity > 0) {
            orderBookManager.addSnapshot(INSTRUMENT_ID, 2L, ASK_PRICE, askQuantity, Side.ASK);
        }
        orderBookManager.endSnapshotSync(INSTRUMENT_ID, SEQUENCE_NUMBER);
    }

    private record Signal(long instrumentId, Direction direction, double strength, long bidPrice, long askPrice) {
    }
}
