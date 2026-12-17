package com.hft.gatewayin;

import java.net.URI;
import java.time.Duration;
import java.util.HashSet;
import java.util.List;
import java.util.Objects;
import java.util.Set;

import org.springframework.boot.context.properties.ConfigurationProperties;

import com.hft.gatewayin.acl.coinbase.CoinbaseCredentials;

@ConfigurationProperties("gateway-in.coinbase")
public record CoinbaseProperties(
        String restUrl,
        URI websocketUrl,
        Duration rateLimitDelay,
        Duration reconnectDelay,
        CoinbaseCredentials credentials,
        List<ProductMapping> products) {

    public CoinbaseProperties {
        Objects.requireNonNull(restUrl, "restUrl");
        Objects.requireNonNull(websocketUrl, "websocketUrl");
        Objects.requireNonNull(rateLimitDelay, "rateLimitDelay");
        Objects.requireNonNull(reconnectDelay, "reconnectDelay");
        Objects.requireNonNull(credentials, "credentials");
        if (products == null || products.isEmpty()) {
            throw new IllegalArgumentException("products must not be empty");
        }
        Set<String> productIds = new HashSet<>();
        Set<Long> instrumentIds = new HashSet<>();
        for (ProductMapping product : products) {
            if (!productIds.add(product.productId())) {
                throw new IllegalArgumentException("Duplicate product: " + product.productId());
            }
            if (!instrumentIds.add(product.instrumentId())) {
                throw new IllegalArgumentException("Duplicate instrument: " + product.instrumentId());
            }
        }
        products = List.copyOf(products);
    }

    public List<String> productIds() {
        return products.stream().map(ProductMapping::productId).toList();
    }
}
