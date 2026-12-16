package com.hft.tradingengine.orderbook;

public enum OperationResult {
    APPLIED,
    IGNORED,
    DUPLICATE_ORDER,
    UNKNOWN_ORDER,
    INVALID_QUANTITY
}
