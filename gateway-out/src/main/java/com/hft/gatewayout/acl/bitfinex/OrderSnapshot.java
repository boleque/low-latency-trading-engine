package com.hft.gatewayout.acl.bitfinex;

import java.util.List;

public record OrderSnapshot(
        List<BitfinexOrder> orders
) implements BitfinexMessage {
}
