package com.hft.gatewayin.acl.bitfinex;

public record OtherEvent(
        String event
) implements BitfinexMessage {
}
