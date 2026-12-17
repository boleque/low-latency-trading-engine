package com.hft.gatewayin.acl.bitfinex;

public record Heartbeat(
        long chanId,
        long sequence
) implements BitfinexMessage {
}
