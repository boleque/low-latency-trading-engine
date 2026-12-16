package com.hft.transport.api;

public interface MessageReceiver extends AutoCloseable {
    int poll(int fragmentLimit);

    @Override
    void close();
}
