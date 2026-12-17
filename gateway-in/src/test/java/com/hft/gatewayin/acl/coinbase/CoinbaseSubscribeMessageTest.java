package com.hft.gatewayin.acl.coinbase;

import java.nio.charset.StandardCharsets;
import java.util.Base64;
import java.util.List;

import javax.crypto.Mac;
import javax.crypto.spec.SecretKeySpec;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;

public class CoinbaseSubscribeMessageTest {

    private static final String SECRET = Base64.getEncoder().encodeToString("test-secret".getBytes(StandardCharsets.UTF_8));
    private static final CoinbaseCredentials CREDENTIALS = new CoinbaseCredentials("test-key", SECRET, "test-passphrase");

    @Test
    void shouldCreateSignedSubscriptionToFullChannel() throws Exception {
        JsonNode message = new ObjectMapper().readTree(
                CoinbaseSubscribeMessage.create(List.of("BTC-USD", "ETH-USD"), CREDENTIALS, 1_700_000_000L));

        assertEquals("subscribe", message.get("type").asText());
        assertEquals(List.of("BTC-USD", "ETH-USD"),
                List.of(message.get("product_ids").get(0).asText(), message.get("product_ids").get(1).asText()));
        assertEquals(1, message.get("channels").size());
        assertEquals("full", message.get("channels").get(0).asText());
        assertEquals("test-key", message.get("key").asText());
        assertEquals("test-passphrase", message.get("passphrase").asText());
        assertEquals("1700000000", message.get("timestamp").asText());
        assertEquals(expectedSignature("1700000000GET/users/self/verify"), message.get("signature").asText());
    }

    @Test
    void shouldNotExposeSecretInCredentialsToString() {
        assertFalse(CREDENTIALS.toString().contains(SECRET));
        assertFalse(CREDENTIALS.toString().contains("test-passphrase"));
    }

    private static String expectedSignature(String prehash) throws Exception {
        Mac mac = Mac.getInstance("HmacSHA256");
        mac.init(new SecretKeySpec("test-secret".getBytes(StandardCharsets.UTF_8), "HmacSHA256"));
        return Base64.getEncoder().encodeToString(mac.doFinal(prehash.getBytes(StandardCharsets.UTF_8)));
    }

    @ParameterizedTest
    @ValueSource(strings = {"", " "})
    void shouldRejectBlankCredentials(String blank) {
        assertThrows(IllegalArgumentException.class, () -> new CoinbaseCredentials(blank, "secret", "passphrase"));
        assertThrows(IllegalArgumentException.class, () -> new CoinbaseCredentials("key", blank, "passphrase"));
        assertThrows(IllegalArgumentException.class, () -> new CoinbaseCredentials("key", "secret", blank));
    }
}
