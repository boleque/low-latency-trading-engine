package com.hft.orderbook;

public enum OperationResult {
    APPLIED,
    IGNORED,
    DUPLICATE_ORDER,
    UNKNOWN_ORDER,
    INVALID_QUANTITY,
    SEQUENCE_MISMATCH,
    ORDER_COUNT_MISMATCH,
    INVALID_STATE
}
