package com.hft.gatewayin.acl.coinbase;

import com.fasterxml.jackson.annotation.JsonFormat;
import com.fasterxml.jackson.annotation.JsonPropertyOrder;

@JsonFormat(shape = JsonFormat.Shape.ARRAY)
@JsonPropertyOrder({"price", "size", "orderId"})
public record SnapshotOrder(
        String price,
        String size,
        String orderId
) {
}
