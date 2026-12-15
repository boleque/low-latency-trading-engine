package com.hft.transport.api;

public interface MessageReceiver<T> extends AutoCloseable {
    int poll(MessageHandler<T> handler, int messageLimit);

    @Override
    void close();
}
