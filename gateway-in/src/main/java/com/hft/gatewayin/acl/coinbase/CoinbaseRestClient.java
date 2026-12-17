package com.hft.gatewayin.acl.coinbase;

import java.time.Duration;
import java.util.Objects;
import java.util.function.Supplier;

import org.agrona.concurrent.NanoClock;
import org.springframework.web.client.HttpClientErrorException;
import org.springframework.web.client.RestClient;

public final class CoinbaseRestClient {

    private final RestClient restClient;
    private final NanoClock clock;
    private final long rateLimitDelayNanos;
    private long nextRequestNanos = Long.MIN_VALUE;

    public CoinbaseRestClient(RestClient restClient, NanoClock clock, Duration rateLimitDelay) {
        this.restClient = Objects.requireNonNull(restClient, "restClient");
        this.clock = Objects.requireNonNull(clock, "clock");
        this.rateLimitDelayNanos = rateLimitDelay.toNanos();
        if (rateLimitDelayNanos <= 0) {
            throw new IllegalArgumentException("rateLimitDelay must be positive: " + rateLimitDelay);
        }
    }

    public OrderBookSnapshot fetchSnapshot(String productId) {
        return execute(() -> restClient.get()
                .uri("/products/{productId}/book?level=3", productId)
                .retrieve()
                .body(OrderBookSnapshot.class));
    }

    public Product fetchProduct(String productId) {
        return execute(() -> restClient.get()
                .uri("/products/{productId}", productId)
                .retrieve()
                .body(Product.class));
    }

    private <T> T execute(Supplier<T> request) {
        long now = clock.nanoTime();
        if (now < nextRequestNanos) {
            throw new RequestThrottledException(nextRequestNanos - now);
        }

        try {
            return request.get();
        } catch (HttpClientErrorException.TooManyRequests e) {
            nextRequestNanos = now + retryAfterNanos(e);
            throw e;
        }
    }

    private long retryAfterNanos(HttpClientErrorException.TooManyRequests e) {
        String retryAfter = e.getResponseHeaders() != null ? e.getResponseHeaders().getFirst("Retry-After") : null;
        if (retryAfter == null) {
            return rateLimitDelayNanos;
        }
        try {
            return Duration.ofSeconds(Long.parseLong(retryAfter.trim())).toNanos();
        } catch (NumberFormatException ignored) {
            return rateLimitDelayNanos;
        }
    }
}
