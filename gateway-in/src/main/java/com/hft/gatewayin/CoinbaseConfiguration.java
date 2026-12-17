package com.hft.gatewayin;

import org.agrona.concurrent.SystemNanoClock;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.web.client.RestClient;

import com.hft.gatewayin.acl.coinbase.CoinbaseRestClient;

@Configuration(proxyBeanMethods = false)
@EnableConfigurationProperties(CoinbaseProperties.class)
public class CoinbaseConfiguration {

    @Bean
    public CoinbaseRestClient coinbaseRestClient(RestClient.Builder restClientBuilder, CoinbaseProperties properties) {
        return new CoinbaseRestClient(
                restClientBuilder.baseUrl(properties.restUrl()).build(),
                SystemNanoClock.INSTANCE,
                properties.rateLimitDelay());
    }
}
