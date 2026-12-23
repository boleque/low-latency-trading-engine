package com.hft.bitfinexconnector.out;

enum BitfinexCommand {
    NEW_ORDER("on"),
    CANCEL_ORDER("oc"),
    CANCEL_ORDER_MULTI("oc_multi"),
    UPDATE_ORDER("ou"),
    MULTI_OP("ox_multi"),
    CALC("calc");

    private final String code;

    BitfinexCommand(String code) {
        this.code = code;
    }

    String code() {
        return code;
    }
}
