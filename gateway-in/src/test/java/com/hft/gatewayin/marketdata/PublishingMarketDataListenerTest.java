package com.hft.gatewayin.marketdata;

import java.nio.file.Path;
import java.util.List;
import java.util.concurrent.TimeUnit;

import io.aeron.Aeron;
import io.aeron.Publication;
import io.aeron.Subscription;
import io.aeron.driver.MediaDriver;
import io.aeron.driver.ThreadingMode;
import io.aeron.logbuffer.FragmentHandler;
import org.agrona.CloseHelper;
import org.agrona.concurrent.IdleStrategy;
import org.agrona.concurrent.NoOpIdleStrategy;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import com.hft.gatewayin.acl.coinbase.RecordingMarketDataListener;
import com.hft.marketdata.MarketDataAdapter;
import com.hft.marketdata.MarketDataPublisher;
import com.hft.marketdata.sbe.Side;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.junit.jupiter.api.Assertions.fail;

public class PublishingMarketDataListenerTest {

    private static final String CHANNEL = "aeron:ipc";
    private static final int STREAM_ID = 1001;
    private static final int UNSUBSCRIBED_STREAM_ID = 2002;
    private static final int TERM_LENGTH = 64 * 1024;
    private static final long TIMEOUT_NS = TimeUnit.SECONDS.toNanos(5);
    private static final long INSTRUMENT_ID = 7L;

    @TempDir
    Path tempDir;

    private MediaDriver driver;
    private Aeron aeron;
    private Subscription subscription;
    private Publication publication;
    private final RecordingMarketDataListener received = new RecordingMarketDataListener();
    private FragmentHandler fragmentHandler;
    private int idleCount;

    @BeforeEach
    void setUp() {
        String aeronDir = tempDir.resolve("aeron").toString();
        driver = MediaDriver.launch(new MediaDriver.Context()
                .aeronDirectoryName(aeronDir)
                .threadingMode(ThreadingMode.SHARED)
                .ipcTermBufferLength(TERM_LENGTH)
                .dirDeleteOnShutdown(true));
        aeron = Aeron.connect(new Aeron.Context().aeronDirectoryName(aeronDir));
        subscription = aeron.addSubscription(CHANNEL, STREAM_ID);
        publication = aeron.addExclusivePublication(CHANNEL, STREAM_ID);
        awaitConnected(publication);

        MarketDataAdapter adapter = new MarketDataAdapter(received);
        fragmentHandler = (buffer, offset, length, header) -> adapter.onMessage(buffer, offset, length);
    }

    @AfterEach
    void tearDown() {
        CloseHelper.closeAll(publication, subscription, aeron, driver);
    }

    @Test
    void shouldPublishAllMessageTypesInOrder() {
        PublishingMarketDataListener listener = new PublishingMarketDataListener(
                new MarketDataPublisher(publication), NoOpIdleStrategy.INSTANCE);

        listener.onSnapshotStart(INSTRUMENT_ID, 0L, 1L);
        listener.onSnapshotOrder(INSTRUMENT_ID, 1L, Side.BID, 100L, 10L);
        listener.onSnapshotEnd(INSTRUMENT_ID, 0L);
        listener.onOrderAdd(INSTRUMENT_ID, 1L, 2L, Side.ASK, 101L, 20L);
        listener.onOrderModify(INSTRUMENT_ID, 2L, 2L, 15L);
        listener.onOrderDelete(INSTRUMENT_ID, 3L, 2L);

        pollUntilReceived(6);
        assertEquals(List.of(
                List.of("snapshotStart", INSTRUMENT_ID, 0L, 1L),
                List.of("snapshotOrder", INSTRUMENT_ID, 1L, Side.BID, 100L, 10L),
                List.of("snapshotEnd", INSTRUMENT_ID, 0L),
                List.of("orderAdd", INSTRUMENT_ID, 1L, 2L, Side.ASK, 101L, 20L),
                List.of("orderModify", INSTRUMENT_ID, 2L, 2L, 15L),
                List.of("orderDelete", INSTRUMENT_ID, 3L, 2L)), received.calls);
    }

    @Test
    void shouldRetryOnBackPressureWithoutLosingMessages() {
        PublishingMarketDataListener listener = new PublishingMarketDataListener(
                new MarketDataPublisher(publication), pollingIdleStrategy());
        int messageCount = TERM_LENGTH;

        for (int i = 1; i <= messageCount; i++) {
            listener.onOrderDelete(INSTRUMENT_ID, i, i);
        }

        pollUntilReceived(messageCount);
        assertTrue(idleCount > 0);
        for (int i = 0; i < messageCount; i++) {
            assertEquals(List.of("orderDelete", INSTRUMENT_ID, (long) i + 1, (long) i + 1), received.calls.get(i));
        }
    }

    @Test
    void shouldFailWhenPublicationIsNotConnected() {
        Publication unsubscribed = aeron.addExclusivePublication(CHANNEL, UNSUBSCRIBED_STREAM_ID);
        try {
            PublishingMarketDataListener listener = new PublishingMarketDataListener(
                    new MarketDataPublisher(unsubscribed), NoOpIdleStrategy.INSTANCE);

            IllegalStateException e = assertThrows(IllegalStateException.class,
                    () -> listener.onOrderDelete(INSTRUMENT_ID, 1L, 1L));
            assertEquals("Market data publication failed: NOT_CONNECTED", e.getMessage());
        } finally {
            unsubscribed.close();
        }
    }

    private IdleStrategy pollingIdleStrategy() {
        return new IdleStrategy() {
            @Override
            public void idle(int workCount) {
                idle();
            }

            @Override
            public void idle() {
                idleCount++;
                subscription.poll(fragmentHandler, 100);
            }

            @Override
            public void reset() {
            }
        };
    }

    private void pollUntilReceived(int count) {
        long deadline = System.nanoTime() + TIMEOUT_NS;
        while (received.calls.size() < count) {
            if (System.nanoTime() > deadline) {
                fail("Timed out waiting for " + count + " messages, received " + received.calls.size());
            }
            subscription.poll(fragmentHandler, 100);
        }
    }

    private static void awaitConnected(Publication publication) {
        long deadline = System.nanoTime() + TIMEOUT_NS;
        while (!publication.isConnected()) {
            if (System.nanoTime() > deadline) {
                fail("Publication did not connect");
            }
            Thread.onSpinWait();
        }
    }
}
