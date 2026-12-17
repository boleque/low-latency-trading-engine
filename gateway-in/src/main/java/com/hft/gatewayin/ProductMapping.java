package com.hft.gatewayin;

import java.util.Objects;

public record ProductMapping(String symbol, long instrumentId) {

    public ProductMapping {
        Objects.requireNonNull(symbol, "symbol");
    }
}
