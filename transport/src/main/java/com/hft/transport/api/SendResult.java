package com.hft.transport.api;

public enum SendResult {
    /** The transport accepted the message; this does not acknowledge delivery. */
    ACCEPTED,
    RETRY_LATER,
    NOT_CONNECTED,
    CLOSED,
    MAX_POSITION_EXCEEDED
}
