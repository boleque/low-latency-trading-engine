package com.hft.gatewayout.acl.bitfinex;

public record OrderUpdate(
        BitfinexOrder order
) implements BitfinexMessage {
}
