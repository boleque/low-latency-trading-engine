package com.hft.gatewayout.acl.bitfinex;

public record AuthEvent(
        String status,
        String message,
        int code
) implements BitfinexMessage {
}
