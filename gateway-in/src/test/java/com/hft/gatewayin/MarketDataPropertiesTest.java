package com.hft.gatewayin;

import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

import static org.junit.jupiter.api.Assertions.assertThrows;

public class MarketDataPropertiesTest {

    @ParameterizedTest
    @ValueSource(ints = {0, -1})
    void shouldRejectNonPositiveQueueCapacity(int queueCapacity) {
        assertThrows(IllegalArgumentException.class, () -> new MarketDataProperties(
                "aeron:ipc", 1001, queueCapacity, 256, IdleStrategyType.BACKOFF, true, null));
    }

    @ParameterizedTest
    @ValueSource(ints = {0, -1})
    void shouldRejectNonPositiveDrainLimit(int drainLimit) {
        assertThrows(IllegalArgumentException.class, () -> new MarketDataProperties(
                "aeron:ipc", 1001, 1024, drainLimit, IdleStrategyType.BACKOFF, true, null));
    }
}
