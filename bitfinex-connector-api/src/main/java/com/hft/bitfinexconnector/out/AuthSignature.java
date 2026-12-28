package com.hft.bitfinexconnector.out;

public record AuthSignature(String nonce, String payload, String signature) {
}
