package com.hft.gatewayin.acl.coinbase;

public final class RequestThrottledException extends RuntimeException {

    public RequestThrottledException(long remainingNanos) {
        super("Coinbase request throttled for another " + remainingNanos + " ns");
    }
}
