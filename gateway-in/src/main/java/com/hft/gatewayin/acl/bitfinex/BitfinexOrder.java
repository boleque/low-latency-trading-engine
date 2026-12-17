package com.hft.gatewayin.acl.bitfinex;

import java.math.BigDecimal;

public record BitfinexOrder(
        long orderId,
        BigDecimal price,
        BigDecimal amount
) {
}
