package com.hft.tradingengine.marketdata;

import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

import static org.junit.jupiter.api.Assertions.assertThrows;

public class MarketDataPropertiesTest {

    @ParameterizedTest
    @ValueSource(ints = {0, -1})
    void shouldRejectNonPositiveFragmentLimit(int fragmentLimit) {
        assertThrows(IllegalArgumentException.class, () -> new MarketDataProperties(
                "aeron:ipc", 1001, fragmentLimit, IdleStrategyType.BACKOFF, true, null));
    }
}
