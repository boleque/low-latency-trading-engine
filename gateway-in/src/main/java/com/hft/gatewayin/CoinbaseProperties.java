package com.hft.gatewayin;

import java.time.Duration;
import java.util.Objects;

import org.springframework.boot.context.properties.ConfigurationProperties;

@ConfigurationProperties("gateway-in.coinbase")
public record CoinbaseProperties(
        String restUrl,
        Duration rateLimitDelay) {

    public CoinbaseProperties {
        Objects.requireNonNull(restUrl, "restUrl");
        Objects.requireNonNull(rateLimitDelay, "rateLimitDelay");
    }
}
