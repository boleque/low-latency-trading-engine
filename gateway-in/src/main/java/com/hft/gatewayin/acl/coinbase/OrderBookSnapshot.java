package com.hft.gatewayin.acl.coinbase;

import java.util.List;

import com.fasterxml.jackson.annotation.JsonIgnoreProperties;

@JsonIgnoreProperties(ignoreUnknown = true)
public record OrderBookSnapshot(
        long sequence,
        List<SnapshotOrder> bids,
        List<SnapshotOrder> asks
) {
}
