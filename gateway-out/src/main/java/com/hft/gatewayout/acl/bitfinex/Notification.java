package com.hft.gatewayout.acl.bitfinex;

public record Notification(
        String type,
        String status,
        String text,
        BitfinexOrder order
) implements BitfinexMessage {
}
