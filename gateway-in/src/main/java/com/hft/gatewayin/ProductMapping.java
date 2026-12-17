package com.hft.gatewayin;

import java.util.Objects;

public record ProductMapping(String productId, long instrumentId) {

    public ProductMapping {
        Objects.requireNonNull(productId, "productId");
    }
}
