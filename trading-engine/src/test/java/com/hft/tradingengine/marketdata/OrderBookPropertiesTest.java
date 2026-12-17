package com.hft.tradingengine.marketdata;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertDoesNotThrow;
import static org.junit.jupiter.api.Assertions.assertThrows;

public class OrderBookPropertiesTest {

    @Test
    void shouldAcceptZeroValues() {
        assertDoesNotThrow(() -> new OrderBookProperties(0, 0, 0));
    }

    @Test
    void shouldRejectNegativeValues() {
        assertThrows(IllegalArgumentException.class, () -> new OrderBookProperties(-1, 16, 8));
        assertThrows(IllegalArgumentException.class, () -> new OrderBookProperties(16, -1, 8));
        assertThrows(IllegalArgumentException.class, () -> new OrderBookProperties(16, 16, -1));
    }
}
