package com.hft.gatewayout.acl.bitfinex;

public record OtherEvent(
        String event
) implements BitfinexMessage {
}
