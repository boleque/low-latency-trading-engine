package com.hft.gatewayout.acl.bitfinex;

import java.util.List;
import java.util.Objects;

import org.agrona.DirectBuffer;

public final class BitfinexParser {

    private final List<BitfinexInstrument> instruments;
    private final BitfinexListener listener;

    public BitfinexParser(List<BitfinexInstrument> instruments, BitfinexListener listener) {
        this.instruments = List.copyOf(instruments);
        this.listener = Objects.requireNonNull(listener, "listener");
    }

    public void parse(DirectBuffer buffer, int offset, int length) {
        throw new UnsupportedOperationException("Bitfinex parser is not implemented yet");
    }
}
