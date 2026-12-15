package com.hft.transport.api;


@FunctionalInterface
public interface MessageHandler<T> {
    void onMessage(T message);   
}
