package com.hft.gatewayout.acl.bitfinex;

public record TradeUpdate(
        BitfinexTrade trade
) implements BitfinexMessage {
}
