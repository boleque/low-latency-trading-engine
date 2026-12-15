package com.hft.transport.api;

import org.agrona.DirectBuffer;

@FunctionalInterface
public interface MessageDecoder<T> {
    T decode(DirectBuffer buffer, int offset, int length);
}
