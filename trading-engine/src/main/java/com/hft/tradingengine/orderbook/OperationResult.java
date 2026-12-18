package com.hft.tradingengine.orderbook;

public enum OperationResult {
    APPLIED,
    IGNORED,
    DUPLICATE_ORDER,
    UNKNOWN_ORDER,
    INVALID_QUANTITY,
    INVALID_PRICE,
    INVALID_SIDE,
    INVALID_ORDER_COUNT,
    SEQUENCE_MISMATCH,
    ORDER_COUNT_MISMATCH,
    INVALID_STATE
}
