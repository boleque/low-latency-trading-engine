package com.hft.gatewayout.acl.bitfinex;

import java.math.BigDecimal;

public record NewOrderRequest(
        long cid,
        String type,
        String symbol,
        BigDecimal amount,
        BigDecimal price
) {
}
