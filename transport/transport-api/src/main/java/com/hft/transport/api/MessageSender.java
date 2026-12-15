package com.hft.transport.api;

public interface MessageSender<T> extends AutoCloseable {
    SendResult send(T message);

    @Override
    void close();
}
