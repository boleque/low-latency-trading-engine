package com.hft.gatewayin.acl.coinbase;

import com.fasterxml.jackson.annotation.JsonProperty;

public enum Side {
    @JsonProperty("buy")
    BUY,
    @JsonProperty("sell")
    SELL
}
