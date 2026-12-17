package com.hft.gatewayin;

import java.net.URI;
import java.time.Duration;
import java.util.HashSet;
import java.util.List;
import java.util.Objects;
import java.util.Set;

import org.springframework.boot.context.properties.ConfigurationProperties;

@ConfigurationProperties("gateway-in.bitfinex")
public record BitfinexProperties(
        URI websocketUrl,
        Duration reconnectDelay,
        int bookLength,
        List<ProductMapping> products) {

    public BitfinexProperties {
        Objects.requireNonNull(websocketUrl, "websocketUrl");
        Objects.requireNonNull(reconnectDelay, "reconnectDelay");
        if (bookLength <= 0) {
            throw new IllegalArgumentException("bookLength must be positive: " + bookLength);
        }
        if (products == null || products.isEmpty()) {
            throw new IllegalArgumentException("products must not be empty");
        }
        Set<String> symbols = new HashSet<>();
        Set<Long> instrumentIds = new HashSet<>();
        for (ProductMapping product : products) {
            if (!symbols.add(product.symbol())) {
                throw new IllegalArgumentException("Duplicate product: " + product.symbol());
            }
            if (!instrumentIds.add(product.instrumentId())) {
                throw new IllegalArgumentException("Duplicate instrument: " + product.instrumentId());
            }
        }
        products = List.copyOf(products);
    }

    public List<String> symbols() {
        return products.stream().map(ProductMapping::symbol).toList();
    }
}
