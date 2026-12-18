package com.hft.gatewayout.acl.bitfinex;

public record TradeExecuted(
        BitfinexTrade trade
) implements BitfinexMessage {
}
