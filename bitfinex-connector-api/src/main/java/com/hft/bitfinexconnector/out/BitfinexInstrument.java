package com.hft.bitfinexconnector.out;

public record BitfinexInstrument(
        String symbol,
        String baseCurrency,
        long instrumentId
) {
}
