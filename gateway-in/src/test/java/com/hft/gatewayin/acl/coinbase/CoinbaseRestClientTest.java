package com.hft.gatewayin.acl.coinbase;

import java.time.Duration;
import java.util.List;

import org.junit.jupiter.api.Test;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpMethod;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.test.web.client.MockRestServiceServer;
import org.springframework.web.client.HttpClientErrorException;
import org.springframework.web.client.HttpServerErrorException;
import org.springframework.web.client.RestClient;

import static org.junit.jupiter.api.Assertions.assertDoesNotThrow;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.method;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.requestTo;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withStatus;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withSuccess;

public class CoinbaseRestClientTest {

    private static final String BASE_URL = "https://api.coinbase.test";
    private static final String SNAPSHOT_URL = BASE_URL + "/products/BTC-USD/book?level=3";
    private static final String PRODUCT_URL = BASE_URL + "/products/BTC-USD";
    private static final String SNAPSHOT_JSON = """
            {"sequence": 3, "bids": [["100.00", "0.2", "bid-uuid"]], "asks": [["101.00", "0.1", "ask-uuid"]]}
            """;
    private static final long MILLIS = 1_000_000L;

    private final RestClient.Builder builder = RestClient.builder().baseUrl(BASE_URL);
    private final MockRestServiceServer server = MockRestServiceServer.bindTo(builder).build();
    private long now;
    private final CoinbaseRestClient client = new CoinbaseRestClient(builder.build(), () -> now, Duration.ofSeconds(1));

    @Test
    void shouldFetchSnapshot() {
        server.expect(requestTo(SNAPSHOT_URL)).andExpect(method(HttpMethod.GET))
                .andRespond(withSuccess(SNAPSHOT_JSON, MediaType.APPLICATION_JSON));

        assertEquals(new OrderBookSnapshot(3L,
                        List.of(new SnapshotOrder("100.00", "0.2", "bid-uuid")),
                        List.of(new SnapshotOrder("101.00", "0.1", "ask-uuid"))),
                client.fetchSnapshot("BTC-USD"));
        server.verify();
    }

    @Test
    void shouldFetchProduct() {
        server.expect(requestTo(PRODUCT_URL)).andExpect(method(HttpMethod.GET))
                .andRespond(withSuccess("""
                        {"id": "BTC-USD", "base_currency": "BTC", "quote_currency": "USD",
                         "quote_increment": "0.01", "base_increment": "0.00000001", "status": "online"}
                        """, MediaType.APPLICATION_JSON));

        assertEquals(new Product("BTC-USD", "0.01", "0.00000001"), client.fetchProduct("BTC-USD"));
        server.verify();
    }

    @Test
    void shouldNotDelayRequestsAfterSuccessOrOtherErrors() {
        server.expect(requestTo(SNAPSHOT_URL)).andRespond(withSuccess(SNAPSHOT_JSON, MediaType.APPLICATION_JSON));
        server.expect(requestTo(SNAPSHOT_URL)).andRespond(withStatus(HttpStatus.INTERNAL_SERVER_ERROR));
        server.expect(requestTo(SNAPSHOT_URL)).andRespond(withSuccess(SNAPSHOT_JSON, MediaType.APPLICATION_JSON));

        client.fetchSnapshot("BTC-USD");
        assertThrows(HttpServerErrorException.class, () -> client.fetchSnapshot("BTC-USD"));
        assertDoesNotThrow(() -> client.fetchSnapshot("BTC-USD"));
        server.verify();
    }

    @Test
    void shouldWaitRetryAfterOnTooManyRequests() {
        HttpHeaders headers = new HttpHeaders();
        headers.add("Retry-After", "2");
        server.expect(requestTo(SNAPSHOT_URL)).andRespond(withStatus(HttpStatus.TOO_MANY_REQUESTS).headers(headers));
        server.expect(requestTo(PRODUCT_URL)).andRespond(withSuccess("{\"id\": \"BTC-USD\"}", MediaType.APPLICATION_JSON));
        assertThrows(HttpClientErrorException.TooManyRequests.class, () -> client.fetchSnapshot("BTC-USD"));

        now = 1999 * MILLIS;
        assertThrows(RequestThrottledException.class, () -> client.fetchSnapshot("BTC-USD"));
        assertThrows(RequestThrottledException.class, () -> client.fetchProduct("BTC-USD"));

        now = 2000 * MILLIS;
        assertDoesNotThrow(() -> client.fetchProduct("BTC-USD"));
        server.verify();
    }

    @Test
    void shouldWaitRateLimitDelayWhenRetryAfterIsMissing() {
        server.expect(requestTo(SNAPSHOT_URL)).andRespond(withStatus(HttpStatus.TOO_MANY_REQUESTS));
        server.expect(requestTo(SNAPSHOT_URL)).andRespond(withSuccess(SNAPSHOT_JSON, MediaType.APPLICATION_JSON));
        assertThrows(HttpClientErrorException.TooManyRequests.class, () -> client.fetchSnapshot("BTC-USD"));

        now = 999 * MILLIS;
        assertThrows(RequestThrottledException.class, () -> client.fetchSnapshot("BTC-USD"));

        now = 1000 * MILLIS;
        assertDoesNotThrow(() -> client.fetchSnapshot("BTC-USD"));
        server.verify();
    }

    @Test
    void shouldRejectNonPositiveRateLimitDelay() {
        assertThrows(IllegalArgumentException.class,
                () -> new CoinbaseRestClient(RestClient.create(), () -> 0, Duration.ZERO));
    }
}
