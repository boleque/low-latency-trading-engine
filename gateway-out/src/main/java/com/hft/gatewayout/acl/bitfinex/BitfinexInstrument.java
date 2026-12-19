package com.hft.gatewayout.acl.bitfinex;

public record BitfinexInstrument(
        String symbol,
        String baseCurrency,
        long instrumentId
) {
}
