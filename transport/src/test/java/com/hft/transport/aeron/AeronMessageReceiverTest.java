package com.hft.transport.aeron;

import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.TimeUnit;

import io.aeron.Aeron;
import io.aeron.Publication;
import io.aeron.Subscription;
import io.aeron.driver.MediaDriver;
import io.aeron.driver.ThreadingMode;
import org.agrona.CloseHelper;
import org.agrona.concurrent.UnsafeBuffer;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import com.hft.transport.api.MessageHandler;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.junit.jupiter.api.Assertions.fail;

public class AeronMessageReceiverTest {

    private static final String CHANNEL = "aeron:ipc";
    private static final int STREAM_ID = 1001;
    private static final int TERM_LENGTH = 64 * 1024;
    private static final long TIMEOUT_NS = TimeUnit.SECONDS.toNanos(5);

    @TempDir
    Path aeronDir;

    private MediaDriver driver;
    private Aeron aeron;
    private Publication publication;
    private Subscription subscription;
    private AeronMessageReceiver receiver;
    private final List<byte[]> received = new ArrayList<>();

    @BeforeEach
    void setUp() {
        driver = MediaDriver.launch(new MediaDriver.Context()
                .aeronDirectoryName(aeronDir.toString())
                .threadingMode(ThreadingMode.SHARED)
                .ipcTermBufferLength(TERM_LENGTH)
                .dirDeleteOnStart(true)
                .dirDeleteOnShutdown(true));
        aeron = Aeron.connect(new Aeron.Context().aeronDirectoryName(aeronDir.toString()));
        subscription = aeron.addSubscription(CHANNEL, STREAM_ID);
        publication = aeron.addExclusivePublication(CHANNEL, STREAM_ID);
        awaitConnected();

        MessageHandler handler = (buffer, offset, length) -> {
            byte[] bytes = new byte[length];
            buffer.getBytes(offset, bytes);
            received.add(bytes);
        };
        receiver = new AeronMessageReceiver(subscription, handler);
    }

    @AfterEach
    void tearDown() {
        CloseHelper.closeAll(receiver, publication, aeron, driver);
    }

    @Test
    void shouldDeliverMessageBytesToHandler() {
        byte[] message = {1, 2, 3, 4, 5};

        offer(message);
        pollUntilReceived(1);

        assertEquals(1, received.size());
        assertArrayEquals(message, received.get(0));
    }

    @Test
    void shouldReturnZeroWhenThereAreNoMessages() {
        assertEquals(0, receiver.poll(10));
        assertTrue(received.isEmpty());
    }

    @Test
    void shouldNotPollMoreFragmentsThanLimit() {
        offer(new byte[] {1});
        offer(new byte[] {2});
        offer(new byte[] {3});

        long deadline = System.nanoTime() + TIMEOUT_NS;
        int fragments;
        while ((fragments = receiver.poll(1)) == 0) {
            checkDeadline(deadline);
        }

        assertEquals(1, fragments);
        assertEquals(1, received.size());
        assertArrayEquals(new byte[] {1}, received.get(0));

        pollUntilReceived(3);
        assertArrayEquals(new byte[] {2}, received.get(1));
        assertArrayEquals(new byte[] {3}, received.get(2));
    }

    @Test
    void shouldReassembleMessageLargerThanMtu() {
        byte[] message = new byte[publication.maxPayloadLength() * 3 + 7];
        for (int i = 0; i < message.length; i++) {
            message[i] = (byte) i;
        }

        offer(message);
        pollUntilReceived(1);

        assertEquals(1, received.size());
        assertArrayEquals(message, received.get(0));
    }

    @Test
    void shouldCloseSubscription() {
        receiver.close();

        assertTrue(subscription.isClosed());
    }

    @Test
    void shouldRejectNegativeFragmentLimit() {
        assertThrows(IllegalArgumentException.class, () -> receiver.poll(-1));
    }

    @Test
    void shouldRejectNullArguments() {
        MessageHandler handler = (buffer, offset, length) -> { };

        assertThrows(NullPointerException.class, () -> new AeronMessageReceiver(null, handler));
        assertThrows(NullPointerException.class, () -> new AeronMessageReceiver(subscription, null));
    }

    private void awaitConnected() {
        long deadline = System.nanoTime() + TIMEOUT_NS;
        while (!publication.isConnected() || !subscription.isConnected()) {
            checkDeadline(deadline);
            Thread.onSpinWait();
        }
    }

    private void offer(byte[] message) {
        UnsafeBuffer buffer = new UnsafeBuffer(message);
        long deadline = System.nanoTime() + TIMEOUT_NS;
        while (publication.offer(buffer, 0, message.length) < 0) {
            checkDeadline(deadline);
            Thread.onSpinWait();
        }
    }

    private void pollUntilReceived(int count) {
        long deadline = System.nanoTime() + TIMEOUT_NS;
        while (received.size() < count) {
            if (receiver.poll(10) == 0) {
                checkDeadline(deadline);
                Thread.onSpinWait();
            }
        }
    }

    private static void checkDeadline(long deadline) {
        if (System.nanoTime() > deadline) {
            fail("Timed out waiting for Aeron");
        }
    }
}
