package com.hft.gatewayin.acl.coinbase;

import com.fasterxml.jackson.annotation.JsonIgnoreProperties;
import com.fasterxml.jackson.databind.PropertyNamingStrategies;
import com.fasterxml.jackson.databind.annotation.JsonNaming;

@JsonIgnoreProperties(ignoreUnknown = true)
@JsonNaming(PropertyNamingStrategies.SnakeCaseStrategy.class)
public record DoneMessage(
        String productId,
        long sequence,
        String orderId,
        Side side,
        String price,
        String remainingSize,
        String reason
) implements CoinbaseMessage {
}
