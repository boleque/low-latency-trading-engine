package com.hft.gatewayin.acl.bitfinex;

public record SubscribedEvent(
        long chanId,
        String symbol
) implements BitfinexMessage {
}
