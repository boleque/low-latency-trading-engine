package com.hft.gatewayout.acl.bitfinex;

public record OrderNew(
        BitfinexOrder order
) implements BitfinexMessage {
}
