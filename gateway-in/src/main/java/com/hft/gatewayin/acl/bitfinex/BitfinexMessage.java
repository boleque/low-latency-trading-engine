package com.hft.gatewayin.acl.bitfinex;

public sealed interface BitfinexMessage
        permits SubscribedEvent, ConfEvent, ErrorEvent, OtherEvent, BookSnapshot, BookUpdate, Heartbeat {
}
