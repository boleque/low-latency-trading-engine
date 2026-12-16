package com.hft.transport;

public interface MessageReceiver extends AutoCloseable {
    int poll(int fragmentLimit);

    @Override
    void close();
}
