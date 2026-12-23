package com.hft.bitfinexconnector.marketdata;

import java.util.ArrayList;
import java.util.List;

public final class BitfinexBookCommands {

    public static final long SEQUENCE_FLAG = 65536;

    private static final String CONF = "{\"event\":\"conf\",\"flags\":" + SEQUENCE_FLAG + "}";
    private static final String SUBSCRIBE =
            "{\"event\":\"subscribe\",\"channel\":\"book\",\"symbol\":\"%s\",\"prec\":\"R0\",\"len\":\"%d\"}";

    private BitfinexBookCommands() {
    }

    public static List<String> onConnectMessages(List<String> symbols, int bookLength) {
        List<String> messages = new ArrayList<>(symbols.size() + 1);
        messages.add(CONF);
        for (String symbol : symbols) {
            messages.add(String.format(SUBSCRIBE, symbol, bookLength));
        }
        return List.copyOf(messages);
    }
}
