package com.hft.orderbook;

public enum OperationResult {
    APPLIED,
    IGNORED,
    DUPLICATE_ORDER,
    UNKNOWN_ORDER,
    INVALID_QUANTITY
}
