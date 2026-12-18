package com.hft.gatewayout.acl.bitfinex;

public sealed interface BitfinexMessage
        permits AuthEvent, ErrorEvent, OtherEvent, Heartbeat,
        OrderSnapshot, OrderNew, OrderUpdate, OrderClosed,
        TradeExecuted, TradeUpdate,
        WalletSnapshot, WalletUpdate,
        Notification {
}
