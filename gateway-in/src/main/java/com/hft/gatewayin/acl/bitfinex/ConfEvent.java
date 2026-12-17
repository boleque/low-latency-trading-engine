package com.hft.gatewayin.acl.bitfinex;

public record ConfEvent(
        String status,
        long flags
) implements BitfinexMessage {
}
