package com.hft.transport;

import org.agrona.DirectBuffer;

@FunctionalInterface
public interface MessageHandler {
    void onMessage(DirectBuffer buffer, int offset, int length);
}
