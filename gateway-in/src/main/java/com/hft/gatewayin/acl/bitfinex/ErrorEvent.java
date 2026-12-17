package com.hft.gatewayin.acl.bitfinex;

public record ErrorEvent(
        String message,
        int code
) implements BitfinexMessage {
}
