package com.hft.gatewayout.acl.bitfinex;

public record ErrorEvent(
        String message,
        int code
) implements BitfinexMessage {
}
