package com.hft.gatewayout.acl.bitfinex;

import java.math.BigDecimal;

public record BitfinexOrder(
        long id,
        long cid,
        String symbol,
        BigDecimal amount,
        BigDecimal amountOrig,
        String orderType,
        String status,
        BigDecimal price,
        BigDecimal priceAvg
) {
}
