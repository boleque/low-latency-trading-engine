package com.hft.gatewayin.acl.bitfinex;

import java.util.List;

public record BookSnapshot(
        long chanId,
        List<BitfinexOrder> orders,
        long sequence
) implements BitfinexMessage {
}
