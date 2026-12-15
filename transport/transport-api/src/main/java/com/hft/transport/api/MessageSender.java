package com.hft.transport.api;

public interface MessageSender<T> extends AutoCloseable {
    long send(T message);

    @Override
    void close();
}
