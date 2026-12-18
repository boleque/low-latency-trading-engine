package com.hft.gatewayout.acl.bitfinex;

import java.util.List;

public record AuthRequest(
        String apiKey,
        String authSig,
        String authNonce,
        String authPayload,
        int dms,
        List<String> filter
) {
}
