package com.hft.gatewayin;

import java.net.URI;
import java.time.Duration;
import java.util.List;

import org.junit.jupiter.api.Test;

import com.hft.gatewayin.acl.coinbase.CoinbaseCredentials;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

public class CoinbasePropertiesTest {

    @Test
    void shouldExposeProductIdsInConfiguredOrder() {
        CoinbaseProperties properties = properties(List.of(
                new ProductMapping("BTC-USD", 1L), new ProductMapping("ETH-USD", 2L)));

        assertEquals(List.of("BTC-USD", "ETH-USD"), properties.productIds());
    }

    @Test
    void shouldRejectMissingProducts() {
        assertThrows(IllegalArgumentException.class, () -> properties(null));
        assertThrows(IllegalArgumentException.class, () -> properties(List.of()));
    }

    @Test
    void shouldRejectDuplicateProduct() {
        assertThrows(IllegalArgumentException.class, () -> properties(List.of(
                new ProductMapping("BTC-USD", 1L), new ProductMapping("BTC-USD", 2L))));
    }

    @Test
    void shouldRejectDuplicateInstrument() {
        assertThrows(IllegalArgumentException.class, () -> properties(List.of(
                new ProductMapping("BTC-USD", 1L), new ProductMapping("ETH-USD", 1L))));
    }

    private static CoinbaseProperties properties(List<ProductMapping> products) {
        return new CoinbaseProperties(
                "https://rest.test",
                URI.create("wss://ws.test"),
                Duration.ofSeconds(1),
                Duration.ofSeconds(5),
                new CoinbaseCredentials("key", "secret", "passphrase"),
                products);
    }
}
