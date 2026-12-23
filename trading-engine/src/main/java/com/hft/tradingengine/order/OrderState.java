package com.hft.tradingengine.order;

/** Lifecycle of the single current order of an instrument. */
public enum OrderState {
    /** No order; a new one may be sent. */
    NONE,
    /** NewOrder sent, waiting for OrderAccepted or OrderRejected. */
    PENDING_NEW,
    /** Accepted by the exchange and resting in the book. */
    LIVE,
    /** CancelOrder sent, waiting for OrderCancelled or CancelRejected. */
    PENDING_CANCEL
}
