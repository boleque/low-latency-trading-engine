package com.hft.gatewayin.acl.coinbase;

import java.util.Objects;

public record CoinbaseCredentials(String key, String secret, String passphrase) {

    public CoinbaseCredentials {
        Objects.requireNonNull(key, "key");
        Objects.requireNonNull(secret, "secret");
        Objects.requireNonNull(passphrase, "passphrase");
    }

    @Override
    public String toString() {
        return "CoinbaseCredentials[key=" + key + ", secret=***, passphrase=***]";
    }
}
