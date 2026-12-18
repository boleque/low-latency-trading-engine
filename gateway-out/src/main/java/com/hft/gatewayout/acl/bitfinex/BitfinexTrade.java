package com.hft.gatewayout.acl.bitfinex;

import java.math.BigDecimal;

public record BitfinexTrade(
        long id,
        String symbol,
        long orderId,
        BigDecimal execAmount,
        BigDecimal execPrice,
        boolean maker,
        BigDecimal fee,
        String feeCurrency,
        long cid
) {
}
