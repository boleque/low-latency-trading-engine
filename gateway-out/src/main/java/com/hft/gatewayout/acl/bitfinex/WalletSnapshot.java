package com.hft.gatewayout.acl.bitfinex;

import java.util.List;

public record WalletSnapshot(
        List<BitfinexWallet> wallets
) implements BitfinexMessage {
}
