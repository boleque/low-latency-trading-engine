package com.hft.gatewayin;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;

import com.hft.gatewayin.acl.coinbase.CoinbaseRestClient;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;

@SpringBootTest
public class GatewayInApplicationTest {

    @Autowired
    private CoinbaseRestClient coinbaseRestClient;

    @Autowired
    private CoinbaseProperties coinbaseProperties;

    @Test
    void shouldCreateCoinbaseRestClientFromConfiguration() {
        assertNotNull(coinbaseRestClient);
        assertEquals("https://api-public.sandbox.exchange.coinbase.com", coinbaseProperties.restUrl());
    }
}
