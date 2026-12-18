package com.hft.gatewayout.acl.bitfinex;

import java.math.BigDecimal;

public record BitfinexWallet(
        String walletType,
        String currency,
        BigDecimal balance,
        BigDecimal balanceAvailable
) {
}
