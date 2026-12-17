package com.hft.gatewayin.acl.bitfinex;

public sealed interface BitfinexMessage
        permits SubscribedEvent, ErrorEvent, OtherEvent, BookSnapshot, BookUpdate, Heartbeat {
}
