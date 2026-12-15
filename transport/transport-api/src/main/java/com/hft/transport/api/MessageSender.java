package com.hft.transport.api;

import org.agrona.DirectBuffer;

public interface MessageSender extends AutoCloseable {
    long send(DirectBuffer buffer, int offset, int length);

    @Override
    void close();
}
