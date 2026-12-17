package com.hft.gatewayin.acl.bitfinex;

public record BookUpdate(
        long chanId,
        BitfinexOrder order,
        long sequence
) implements BitfinexMessage {
}
