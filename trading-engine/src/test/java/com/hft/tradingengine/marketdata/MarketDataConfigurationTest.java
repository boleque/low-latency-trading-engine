package com.hft.tradingengine.marketdata;

import java.nio.file.Path;
import java.util.concurrent.TimeUnit;

import io.aeron.Aeron;
import io.aeron.Publication;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.springframework.boot.WebApplicationType;
import org.springframework.boot.builder.SpringApplicationBuilder;
import org.springframework.context.ConfigurableApplicationContext;

import com.hft.tradingengine.TradingEngineApplication;
import com.hft.tradingengine.orderbookmanager.OrderBookManager;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.junit.jupiter.api.Assertions.fail;

public class MarketDataConfigurationTest {

    private static final String CHANNEL = "aeron:ipc";
    private static final int STREAM_ID = 1001;
    private static final long TIMEOUT_NS = TimeUnit.SECONDS.toNanos(5);

    @TempDir
    Path tempDir;

    @Test
    void shouldStartMarketDataPipelineAndStopItOnShutdown() {
        MarketDataRunner runner;
        Aeron aeron;

        try (ConfigurableApplicationContext context = startContext()) {
            runner = context.getBean(MarketDataRunner.class);
            aeron = context.getBean(AeronResources.class).aeron();

            assertNotNull(context.getBean(OrderBookManager.class));
            assertTrue(runner.isRunning());
            assertFalse(aeron.isClosed());
            assertSubscribed(aeron);
        }

        assertFalse(runner.isRunning());
        assertTrue(aeron.isClosed());
    }

    private ConfigurableApplicationContext startContext() {
        return new SpringApplicationBuilder(TradingEngineApplication.class)
                .web(WebApplicationType.NONE)
                .run(
                        "--trading-engine.market-data.channel=" + CHANNEL,
                        "--trading-engine.market-data.stream-id=" + STREAM_ID,
                        "--trading-engine.market-data.aeron-directory-name=" + tempDir.resolve("aeron"));
    }

    private static void assertSubscribed(Aeron aeron) {
        try (Publication publication = aeron.addPublication(CHANNEL, STREAM_ID)) {
            long deadline = System.nanoTime() + TIMEOUT_NS;
            while (!publication.isConnected()) {
                if (System.nanoTime() > deadline) {
                    fail("Market data subscription did not connect");
                }
                Thread.onSpinWait();
            }
        }
    }
}
