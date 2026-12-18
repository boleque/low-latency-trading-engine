package com.hft.gatewayout.acl.bitfinex;

public record OrderClosed(
        BitfinexOrder order
) implements BitfinexMessage {
}
