package com.hft.gatewayin.acl.coinbase;

import java.nio.charset.StandardCharsets;
import java.security.GeneralSecurityException;
import java.util.Base64;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import javax.crypto.Mac;
import javax.crypto.spec.SecretKeySpec;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.ObjectMapper;

public final class CoinbaseSubscribeMessage {

    private static final String HMAC_ALGORITHM = "HmacSHA256";
    private static final String VERIFY_REQUEST = "GET/users/self/verify";
    private static final ObjectMapper OBJECT_MAPPER = new ObjectMapper();

    private CoinbaseSubscribeMessage() {
    }

    public static String create(List<String> productIds, CoinbaseCredentials credentials, long timestampSeconds) {
        String timestamp = Long.toString(timestampSeconds);
        Map<String, Object> message = new LinkedHashMap<>();
        message.put("type", "subscribe");
        message.put("product_ids", productIds);
        message.put("channels", List.of("full"));
        message.put("signature", sign(credentials.secret(), timestamp + VERIFY_REQUEST));
        message.put("key", credentials.key());
        message.put("passphrase", credentials.passphrase());
        message.put("timestamp", timestamp);
        try {
            return OBJECT_MAPPER.writeValueAsString(message);
        } catch (JsonProcessingException e) {
            throw new IllegalStateException("Cannot write subscribe message", e);
        }
    }

    private static String sign(String secret, String prehash) {
        try {
            Mac mac = Mac.getInstance(HMAC_ALGORITHM);
            mac.init(new SecretKeySpec(Base64.getDecoder().decode(secret), HMAC_ALGORITHM));
            return Base64.getEncoder().encodeToString(mac.doFinal(prehash.getBytes(StandardCharsets.UTF_8)));
        } catch (GeneralSecurityException e) {
            throw new IllegalStateException("Cannot sign subscribe message", e);
        }
    }
}
