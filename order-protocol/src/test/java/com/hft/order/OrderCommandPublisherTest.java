package com.hft.order;

import java.nio.file.Path;
import java.util.ArrayList;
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

import com.hft.order.sbe.BooleanType;
import com.hft.order.sbe.CancelOrderDecoder;
import com.hft.order.sbe.MessageHeaderDecoder;
import com.hft.order.sbe.NewOrderDecoder;
import com.hft.order.sbe.Side;
import com.hft.transport.SendResult;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.fail;

public class OrderCommandPublisherTest {

    private static final String CHANNEL = "aeron:ipc";
    private static final int STREAM_ID = 2001;
    private static final int UNSUBSCRIBED_STREAM_ID = 2002;
    private static final long TIMEOUT_NS = TimeUnit.SECONDS.toNanos(5);

    private static final long CLIENT_ORDER_ID = 1_766_400_000_000L;
    private static final long INSTRUMENT_ID = 1L;
    private static final long PRICE = 4_500_000_000_000L;
    private static final long QUANTITY = 1_000_000L;

    @TempDir
    Path tempDir;

    private MediaDriver driver;
    private Aeron aeron;
    private Subscription subscription;
    private Publication publication;
    private OrderCommandPublisher publisher;
    private final List<List<Object>> received = new ArrayList<>();
    private final MessageHeaderDecoder header = new MessageHeaderDecoder();
    private final NewOrderDecoder newOrder = new NewOrderDecoder();
    private final CancelOrderDecoder cancelOrder = new CancelOrderDecoder();
    private final FragmentHandler fragmentHandler = (buffer, offset, length, ignored) -> {
        header.wrap(buffer, offset);
        int bodyOffset = offset + MessageHeaderDecoder.ENCODED_LENGTH;
        switch (header.templateId()) {
            case NewOrderDecoder.TEMPLATE_ID -> {
                newOrder.wrap(buffer, bodyOffset, header.blockLength(), header.version());
                received.add(List.of("NewOrder", newOrder.clientOrderId(), newOrder.instrumentId(),
                        newOrder.side(), newOrder.price(), newOrder.quantity(), newOrder.postOnly()));
            }
            case CancelOrderDecoder.TEMPLATE_ID -> {
                cancelOrder.wrap(buffer, bodyOffset, header.blockLength(), header.version());
                received.add(List.of("CancelOrder", cancelOrder.clientOrderId(), cancelOrder.instrumentId()));
            }
            default -> fail("Unexpected templateId: " + header.templateId());
        }
    };

    @BeforeEach
    void setUp() {
        String aeronDir = tempDir.resolve("aeron").toString();
        driver = MediaDriver.launch(new MediaDriver.Context()
                .aeronDirectoryName(aeronDir)
                .threadingMode(ThreadingMode.SHARED)
                .dirDeleteOnShutdown(true));
        aeron = Aeron.connect(new Aeron.Context().aeronDirectoryName(aeronDir));
        subscription = aeron.addSubscription(CHANNEL, STREAM_ID);
        publication = aeron.addExclusivePublication(CHANNEL, STREAM_ID);
        awaitConnected(publication);
        publisher = new OrderCommandPublisher(publication);
    }

    @AfterEach
    void tearDown() {
        CloseHelper.closeAll(publication, subscription, aeron, driver);
    }

    @Test
    void shouldDeliverCommandsInPublishOrder() {
        assertEquals(SendResult.ACCEPTED,
                publisher.publishNewOrder(CLIENT_ORDER_ID, INSTRUMENT_ID, Side.BUY, PRICE, QUANTITY, true));
        assertEquals(SendResult.ACCEPTED,
                publisher.publishNewOrder(CLIENT_ORDER_ID + 1, INSTRUMENT_ID, Side.SELL, PRICE, QUANTITY, false));
        assertEquals(SendResult.ACCEPTED,
                publisher.publishCancelOrder(CLIENT_ORDER_ID, INSTRUMENT_ID));

        pollUntilReceived(3);

        assertEquals(List.of(
                List.of("NewOrder", CLIENT_ORDER_ID, INSTRUMENT_ID, Side.BUY, PRICE, QUANTITY, BooleanType.TRUE),
                List.of("NewOrder", CLIENT_ORDER_ID + 1, INSTRUMENT_ID, Side.SELL, PRICE, QUANTITY, BooleanType.FALSE),
                List.of("CancelOrder", CLIENT_ORDER_ID, INSTRUMENT_ID)),
                received);
    }

    @Test
    void shouldRejectInvalidSide() {
        assertThrows(IllegalArgumentException.class,
                () -> publisher.publishNewOrder(CLIENT_ORDER_ID, INSTRUMENT_ID, null, PRICE, QUANTITY, true));
        assertThrows(IllegalArgumentException.class,
                () -> publisher.publishNewOrder(CLIENT_ORDER_ID, INSTRUMENT_ID, Side.NULL_VAL, PRICE, QUANTITY, true));
    }

    @Test
    void shouldReturnNotConnectedWithoutSubscriber() {
        try (Publication unsubscribed = aeron.addExclusivePublication(CHANNEL, UNSUBSCRIBED_STREAM_ID)) {
            OrderCommandPublisher unsubscribedPublisher = new OrderCommandPublisher(unsubscribed);

            assertEquals(SendResult.NOT_CONNECTED,
                    unsubscribedPublisher.publishCancelOrder(CLIENT_ORDER_ID, INSTRUMENT_ID));
        }
    }

    private void pollUntilReceived(int count) {
        long deadline = System.nanoTime() + TIMEOUT_NS;
        while (received.size() < count) {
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
