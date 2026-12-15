package com.hft.transport.api;

import org.agrona.MutableDirectBuffer;

@FunctionalInterface
public interface MessageEncoder<T> {
    int encode(T message, MutableDirectBuffer buffer, int offset);
}
