package com.hft.exchangeconnector;

import org.agrona.DirectBuffer;

public interface ExchangeWebSocket {

    void start();

    void stop();

    boolean isConnected();

    double idleSeconds();

    boolean send(DirectBuffer buffer, int offset, int length);
}
