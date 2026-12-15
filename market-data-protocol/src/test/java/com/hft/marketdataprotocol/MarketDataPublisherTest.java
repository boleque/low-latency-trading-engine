package com.hft.marketdataprotocol;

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
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import com.hft.marketdataprotocol.sbe.Side;
import com.hft.transport.api.SendResult;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.junit.jupiter.api.Assertions.fail;

public class MarketDataPublisherTest {

    private static final String CHANNEL = "aeron:ipc";
    private static final int STREAM_ID = 1001;
    private static final int UNSUBSCRIBED_STREAM_ID = 2002;
    private static final int TERM_LENGTH = 64 * 1024;
    private static final long TIMEOUT_NS = TimeUnit.SECONDS.toNanos(5);

    private static final long INSTRUMENT_ID = 7L;
    private static final long SEQUENCE_NUMBER = 100L;
    private static final long ORDER_ID = 42L;
    private static final long PRICE = 1_050L;
    private static final long QUANTITY = 25L;
    private static final long EXPECTED_ORDER_COUNT = 3L;

    @TempDir
    Path tempDir;

    private MediaDriver driver;
    private Aeron aeron;
    private Subscription subscription;
    private Publication publication;
    private MarketDataPublisher publisher;
    private final RecordingMarketDataListener listener = new RecordingMarketDataListener();
    private FragmentHandler fragmentHandler;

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

        MarketDataAdapter adapter = new MarketDataAdapter(listener);
        fragmentHandler = (buffer, offset, length, header) -> adapter.onMessage(buffer, offset, length);
        publisher = new MarketDataPublisher(publication);
    }

    @AfterEach
    void tearDown() {
        CloseHelper.closeAll(publication, subscription, aeron, driver);
    }

    @Test
    void shouldDeliverAllMessageTypesInPublishOrder() {
        assertEquals(SendResult.ACCEPTED,
                publisher.publishSnapshotStart(INSTRUMENT_ID, SEQUENCE_NUMBER, EXPECTED_ORDER_COUNT));
        assertEquals(SendResult.ACCEPTED,
                publisher.publishSnapshotOrder(INSTRUMENT_ID, ORDER_ID, Side.ASK, PRICE, QUANTITY));
        assertEquals(SendResult.ACCEPTED,
                publisher.publishSnapshotEnd(INSTRUMENT_ID, SEQUENCE_NUMBER));
        assertEquals(SendResult.ACCEPTED,
                publisher.publishOrderAdd(INSTRUMENT_ID, SEQUENCE_NUMBER + 1, ORDER_ID + 1, Side.BID, PRICE, QUANTITY));
        assertEquals(SendResult.ACCEPTED,
                publisher.publishOrderModify(INSTRUMENT_ID, SEQUENCE_NUMBER + 2, ORDER_ID + 1, QUANTITY + 5));
        assertEquals(SendResult.ACCEPTED,
                publisher.publishOrderDelete(INSTRUMENT_ID, SEQUENCE_NUMBER + 3, ORDER_ID + 1));

        pollUntilReceived(6);

        assertEquals(List.of(
                List.of("onSnapshotStart", INSTRUMENT_ID, SEQUENCE_NUMBER, EXPECTED_ORDER_COUNT),
                List.of("onSnapshotOrder", INSTRUMENT_ID, ORDER_ID, Side.ASK, PRICE, QUANTITY),
                List.of("onSnapshotEnd", INSTRUMENT_ID, SEQUENCE_NUMBER),
                List.of("onOrderAdd", INSTRUMENT_ID, SEQUENCE_NUMBER + 1, ORDER_ID + 1, Side.BID, PRICE, QUANTITY),
                List.of("onOrderModify", INSTRUMENT_ID, SEQUENCE_NUMBER + 2, ORDER_ID + 1, QUANTITY + 5),
                List.of("onOrderDelete", INSTRUMENT_ID, SEQUENCE_NUMBER + 3, ORDER_ID + 1)),
                listener.calls);
    }

    @Test
    void shouldRejectInvalidSideWithoutBlockingPublication() {
        assertThrows(IllegalArgumentException.class,
                () -> publisher.publishOrderAdd(INSTRUMENT_ID, SEQUENCE_NUMBER, ORDER_ID, null, PRICE, QUANTITY));
        assertThrows(IllegalArgumentException.class,
                () -> publisher.publishOrderAdd(INSTRUMENT_ID, SEQUENCE_NUMBER, ORDER_ID, Side.NULL_VAL, PRICE, QUANTITY));
        assertThrows(IllegalArgumentException.class,
                () -> publisher.publishSnapshotOrder(INSTRUMENT_ID, ORDER_ID, null, PRICE, QUANTITY));
        assertThrows(IllegalArgumentException.class,
                () -> publisher.publishSnapshotOrder(INSTRUMENT_ID, ORDER_ID, Side.NULL_VAL, PRICE, QUANTITY));

        assertEquals(SendResult.ACCEPTED, publisher.publishOrderDelete(INSTRUMENT_ID, SEQUENCE_NUMBER, ORDER_ID));
        pollUntilReceived(1);

        assertEquals(List.of(List.of("onOrderDelete", INSTRUMENT_ID, SEQUENCE_NUMBER, ORDER_ID)), listener.calls);
    }

    @Test
    void shouldReturnRetryLaterWhenSubscriberFallsBehindAndRecoverAfterPolling() {
        SendResult result = SendResult.ACCEPTED;
        int published = 0;
        while (result == SendResult.ACCEPTED && published < TERM_LENGTH) {
            result = publisher.publishOrderDelete(INSTRUMENT_ID, SEQUENCE_NUMBER + published, ORDER_ID);
            if (result == SendResult.ACCEPTED) {
                published++;
            }
        }
        assertEquals(SendResult.RETRY_LATER, result);
        assertTrue(published > 0);

        pollUntilReceived(published);
        long deadline = System.nanoTime() + TIMEOUT_NS;
        while (publisher.publishOrderDelete(INSTRUMENT_ID, SEQUENCE_NUMBER + published, ORDER_ID)
                != SendResult.ACCEPTED) {
            checkDeadline(deadline);
            subscription.poll(fragmentHandler, 10);
        }
        pollUntilReceived(published + 1);
    }

    @Test
    void shouldReturnNotConnectedWithoutSubscriber() {
        try (Publication unsubscribed = aeron.addExclusivePublication(CHANNEL, UNSUBSCRIBED_STREAM_ID)) {
            MarketDataPublisher unsubscribedPublisher = new MarketDataPublisher(unsubscribed);

            assertEquals(SendResult.NOT_CONNECTED,
                    unsubscribedPublisher.publishOrderDelete(INSTRUMENT_ID, SEQUENCE_NUMBER, ORDER_ID));
        }
    }

    @Test
    void shouldReturnClosedAfterPublicationIsClosed() {
        publication.close();

        assertEquals(SendResult.CLOSED, publisher.publishOrderDelete(INSTRUMENT_ID, SEQUENCE_NUMBER, ORDER_ID));
    }

    @Test
    void shouldRejectNullPublication() {
        assertThrows(NullPointerException.class, () -> new MarketDataPublisher(null));
    }

    private void pollUntilReceived(int count) {
        long deadline = System.nanoTime() + TIMEOUT_NS;
        while (listener.calls.size() < count) {
            if (subscription.poll(fragmentHandler, 10) == 0) {
                checkDeadline(deadline);
                Thread.onSpinWait();
            }
        }
    }

    private static void awaitConnected(Publication publication) {
        long deadline = System.nanoTime() + TIMEOUT_NS;
        while (!publication.isConnected()) {
            checkDeadline(deadline);
            Thread.onSpinWait();
        }
    }

    private static void checkDeadline(long deadline) {
        if (System.nanoTime() > deadline) {
            fail("Timed out waiting for Aeron");
        }
    }
}
