package com.hft.gatewayin.acl.coinbase;

import java.util.Objects;

public record CoinbaseCredentials(String key, String secret, String passphrase) {

    public CoinbaseCredentials {
        requireNonBlank(key, "key");
        requireNonBlank(secret, "secret");
        requireNonBlank(passphrase, "passphrase");
    }

    @Override
    public String toString() {
        return "CoinbaseCredentials[key=" + key + ", secret=***, passphrase=***]";
    }

    private static void requireNonBlank(String value, String name) {
        Objects.requireNonNull(value, name);
        if (value.isBlank()) {
            throw new IllegalArgumentException(name + " must not be blank");
        }
    }
}
