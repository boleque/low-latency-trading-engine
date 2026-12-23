package com.hft.gatewayout.acl.bitfinex;

public record AuthSignature(String nonce, String payload, String signature) {
}
