package com.hft.gatewayin;

import java.nio.file.Path;
import java.util.concurrent.TimeUnit;

import io.aeron.Aeron;
import io.aeron.Subscription;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.springframework.boot.WebApplicationType;
import org.springframework.boot.builder.SpringApplicationBuilder;
import org.springframework.context.ConfigurableApplicationContext;

import com.hft.gatewayin.acl.coinbase.CoinbaseRestClient;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.junit.jupiter.api.Assertions.fail;

public class GatewayInApplicationTest {

    private static final String CHANNEL = "aeron:ipc";
    private static final int STREAM_ID = 1001;
    private static final long TIMEOUT_NS = TimeUnit.SECONDS.toNanos(5);

    @TempDir
    Path tempDir;

    @Test
    void shouldStartGatewayAndStopItOnShutdown() {
        GatewayRunner runner;
        CoinbaseWebSocketRunner webSocketRunner;
        Aeron aeron;

        try (ConfigurableApplicationContext context = startContext()) {
            runner = context.getBean(GatewayRunner.class);
            webSocketRunner = context.getBean(CoinbaseWebSocketRunner.class);
            aeron = context.getBean(AeronResources.class).aeron();

            assertNotNull(context.getBean(CoinbaseRestClient.class));
            assertTrue(runner.isRunning());
            assertTrue(webSocketRunner.isRunning());
            assertFalse(aeron.isClosed());
            assertPublishing(aeron);
        }

        assertFalse(runner.isRunning());
        assertFalse(webSocketRunner.isRunning());
        assertTrue(aeron.isClosed());
    }

    private ConfigurableApplicationContext startContext() {
        return new SpringApplicationBuilder(GatewayInApplication.class)
                .web(WebApplicationType.NONE)
                .run(
                        "--gateway-in.coinbase.websocket-url=ws://localhost:1",
                        "--gateway-in.coinbase.credentials.key=test-key",
                        "--gateway-in.coinbase.credentials.secret=dGVzdC1zZWNyZXQ=",
                        "--gateway-in.coinbase.credentials.passphrase=test-passphrase",
                        "--gateway-in.market-data.channel=" + CHANNEL,
                        "--gateway-in.market-data.stream-id=" + STREAM_ID,
                        "--gateway-in.market-data.aeron-directory-name=" + tempDir.resolve("aeron"));
    }

    private static void assertPublishing(Aeron aeron) {
        try (Subscription subscription = aeron.addSubscription(CHANNEL, STREAM_ID)) {
            long deadline = System.nanoTime() + TIMEOUT_NS;
            while (!subscription.isConnected()) {
                if (System.nanoTime() > deadline) {
                    fail("Market data publication did not connect");
                }
                Thread.onSpinWait();
            }
        }
    }
}
