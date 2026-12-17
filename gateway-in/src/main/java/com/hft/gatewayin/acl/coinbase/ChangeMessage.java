package com.hft.gatewayin.acl.coinbase;

import com.fasterxml.jackson.annotation.JsonIgnoreProperties;
import com.fasterxml.jackson.databind.PropertyNamingStrategies;
import com.fasterxml.jackson.databind.annotation.JsonNaming;

@JsonIgnoreProperties(ignoreUnknown = true)
@JsonNaming(PropertyNamingStrategies.SnakeCaseStrategy.class)
public record ChangeMessage(
        String productId,
        long sequence,
        String orderId,
        Side side,
        String price,
        String oldSize,
        String newSize
) implements CoinbaseMessage {
}
