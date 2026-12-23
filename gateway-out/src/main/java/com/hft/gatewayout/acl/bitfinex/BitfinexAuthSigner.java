package com.hft.gatewayout.acl.bitfinex;

import java.nio.charset.StandardCharsets;
import java.security.GeneralSecurityException;
import java.util.HexFormat;
import java.util.Objects;

import javax.crypto.Mac;
import javax.crypto.spec.SecretKeySpec;

import org.agrona.concurrent.EpochMicroClock;

public final class BitfinexAuthSigner {

    private static final String ALGORITHM = "HmacSHA384";
    private static final String PAYLOAD_PREFIX = "AUTH";

    private final Mac mac;
    private final EpochMicroClock clock;
    private long lastNonce;

    public BitfinexAuthSigner(String apiSecret, EpochMicroClock clock) {
        Objects.requireNonNull(apiSecret, "apiSecret");
        this.clock = Objects.requireNonNull(clock, "clock");
        try {
            mac = Mac.getInstance(ALGORITHM);
            mac.init(new SecretKeySpec(apiSecret.getBytes(StandardCharsets.UTF_8), ALGORITHM));
        } catch (GeneralSecurityException e) {
            throw new IllegalStateException("Cannot initialize " + ALGORITHM, e);
        }
    }

    public AuthSignature sign() {
        String nonce = Long.toString(nextNonce());
        String payload = PAYLOAD_PREFIX + nonce;
        String signature = HexFormat.of().formatHex(mac.doFinal(payload.getBytes(StandardCharsets.US_ASCII)));
        return new AuthSignature(nonce, payload, signature);
    }

    private long nextNonce() {
        lastNonce = Math.max(clock.microTime(), lastNonce + 1);
        return lastNonce;
    }
}
