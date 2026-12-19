package com.hft.gatewayout.acl.bitfinex;

public final class BitfinexParseException extends RuntimeException {

    public BitfinexParseException(String message) {
        super(message);
    }

    public BitfinexParseException(String message, Throwable cause) {
        super(message, cause);
    }
}
