package com.hft.transport.aeron;

import java.util.Objects;

import io.aeron.Publication;
import org.agrona.concurrent.UnsafeBuffer;

import com.hft.transport.api.MessageEncoder;
import com.hft.transport.api.MessageSender;
import com.hft.transport.api.SendResult;


public class AeronMessageSender<T> implements MessageSender<T> {

    private final Publication publication;
    private final MessageEncoder<T> encoder;
    private final UnsafeBuffer buffer;

    public AeronMessageSender(
            Publication publication, MessageEncoder<T> encoder, UnsafeBuffer buffer) {
        this.publication = Objects.requireNonNull(publication, "publication");
        this.encoder = Objects.requireNonNull(encoder, "encoder");
        this.buffer = Objects.requireNonNull(buffer, "buffer");
    }

    @Override
    public SendResult send(T message) {
        int length = encoder.encode(message, buffer, 0);
        if (length <= 0 || length > buffer.capacity()) {
            throw new IllegalArgumentException("Invalid encoded message length: " + length);
        }
        return toSendResult(publication.offer(buffer, 0, length));
    }

    @Override
    public void close() {
        publication.close();
    }

    private static SendResult toSendResult(long position) {
        if (position > 0) {
            return SendResult.ACCEPTED;
        }
        if (position == Publication.BACK_PRESSURED || position == Publication.ADMIN_ACTION) {
            return SendResult.RETRY_LATER;
        }
        if (position == Publication.NOT_CONNECTED) {
            return SendResult.NOT_CONNECTED;
        }
        if (position == Publication.CLOSED) {
            return SendResult.CLOSED;
        }
        if (position == Publication.MAX_POSITION_EXCEEDED) {
            return SendResult.MAX_POSITION_EXCEEDED;
        }
        throw new IllegalStateException("Unexpected Aeron publication result: " + position);
    }
}
