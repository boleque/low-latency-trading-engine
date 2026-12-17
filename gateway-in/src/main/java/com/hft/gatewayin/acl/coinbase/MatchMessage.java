package com.hft.gatewayin.acl.coinbase;

import com.fasterxml.jackson.annotation.JsonIgnoreProperties;
import com.fasterxml.jackson.databind.PropertyNamingStrategies;
import com.fasterxml.jackson.databind.annotation.JsonNaming;

@JsonIgnoreProperties(ignoreUnknown = true)
@JsonNaming(PropertyNamingStrategies.SnakeCaseStrategy.class)
public record MatchMessage(
        String productId,
        long sequence,
        String makerOrderId,
        String takerOrderId,
        Side side,
        String price,
        String size
) implements CoinbaseMessage {
}
