package com.hft.gatewayout.acl.bitfinex;

public record WalletUpdate(
        BitfinexWallet wallet
) implements BitfinexMessage {
}
