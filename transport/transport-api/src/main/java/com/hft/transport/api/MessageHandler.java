package com.hft.transport.api;

import org.agrona.DirectBuffer;

@FunctionalInterface
public interface MessageHandler {
    void onMessage(DirectBuffer buffer, int offset, int length);   
}
