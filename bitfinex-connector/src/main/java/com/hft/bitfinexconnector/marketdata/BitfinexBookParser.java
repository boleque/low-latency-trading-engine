package com.hft.bitfinexconnector.marketdata;

import java.nio.charset.StandardCharsets;
import java.util.Map;
import java.util.Objects;

import org.agrona.DirectBuffer;

import com.hft.bitfinexconnector.BitfinexParseException;
import com.hft.bitfinexconnector.JsonFields;
import com.hft.bitfinexconnector.JsonParseException;

public final class BitfinexBookParser {

    private static final int EVENT_CAPACITY = 16;
    private static final int CHANNEL_MESSAGE_SIZE = 3;
    private static final int ORDER_SIZE = 3;

    private static final byte[] EVENT = ascii("event");
    private static final byte[] SUBSCRIBED = ascii("subscribed");
    private static final byte[] CONF = ascii("conf");
    private static final byte[] ERROR = ascii("error");
    private static final byte[] PREC = ascii("prec");
    private static final byte[] RAW_BOOK = ascii("R0");
    private static final byte[] CHAN_ID = ascii("chanId");
    private static final byte[] SYMBOL = ascii("symbol");
    private static final byte[] STATUS = ascii("status");
    private static final byte[] OK = ascii("OK");
    private static final byte[] FLAGS = ascii("flags");
    private static final byte[] MSG = ascii("msg");
    private static final byte[] CODE = ascii("code");
    private static final byte[] HEARTBEAT = ascii("hb");

    private final byte[][] symbols;
    private final long[] instrumentIds;
    private final BitfinexBookListener listener;
    private final JsonFields message = new JsonFields(EVENT_CAPACITY);
    private final JsonFields payload;
    private final JsonFields order = new JsonFields(ORDER_SIZE);
    private DirectBuffer buffer;
    private int offset;
    private int length;

    public BitfinexBookParser(Map<String, Long> instrumentIdsBySymbol, int bookLength, BitfinexBookListener listener) {
        this.symbols = new byte[instrumentIdsBySymbol.size()][];
        this.instrumentIds = new long[instrumentIdsBySymbol.size()];
        int i = 0;
        for (Map.Entry<String, Long> entry : instrumentIdsBySymbol.entrySet()) {
            symbols[i] = ascii(entry.getKey());
            instrumentIds[i] = entry.getValue();
            i++;
        }
        this.payload = new JsonFields(Math.max(2 * bookLength, ORDER_SIZE));
        this.listener = Objects.requireNonNull(listener, "listener");
    }

    public void parse(DirectBuffer buffer, int offset, int length) {
        this.buffer = buffer;
        this.offset = offset;
        this.length = length;
        try {
            message.split(buffer, offset, length);
            if (message.isObject()) {
                parseEvent();
            } else {
                parseChannelMessage();
            }
        } catch (JsonParseException e) {
            throw new BitfinexParseException(e.getMessage() + ": " + text(), e);
        }
    }

    private void parseEvent() {
        int event = message.find(EVENT);
        if (event < 0) {
            return;
        }
        if (message.textEquals(event, SUBSCRIBED)) {
            parseSubscribed();
        } else if (message.textEquals(event, CONF)) {
            listener.onConf(message.textEquals(require(STATUS), OK), message.readLong(require(FLAGS)));
        } else if (message.textEquals(event, ERROR)) {
            int text = require(MSG);
            listener.onError((int) message.readLong(require(CODE)), buffer,
                    message.textOffset(text), message.textLength(text));
        }
    }

    private void parseSubscribed() {
        if (!message.textEquals(require(PREC), RAW_BOOK)) {
            throw error("Unsupported Bitfinex book precision");
        }
        long chanId = message.readLong(require(CHAN_ID));
        listener.onSubscribed(chanId, instrumentId(require(SYMBOL)));
    }

    private void parseChannelMessage() {
        if (message.count() != CHANNEL_MESSAGE_SIZE) {
            throw error("Unexpected Bitfinex message");
        }
        long chanId = message.readLong(0);
        long sequence = message.readLong(2);

        if (message.isText(1)) {
            if (message.textEquals(1, HEARTBEAT)) {
                listener.onHeartbeat(chanId, sequence);
                return;
            }
            throw error("Unsupported Bitfinex message");
        }
        if (!message.isArray(1)) {
            throw error("Unexpected Bitfinex payload");
        }

        payload.split(buffer, message.start(1), message.length(1));
        if (payload.count() == 0 || payload.isArray(0)) {
            parseSnapshot(chanId, sequence);
            return;
        }
        requireOrder(payload);
        listener.onUpdate(chanId, sequence, payload.readLong(0), payload.readScaled(1), payload.readScaled(2));
    }

    private void parseSnapshot(long chanId, long sequence) {
        for (int i = 0; i < payload.count(); i++) {
            splitOrder(i);
            order.readLong(0);
            order.readScaled(1);
            order.readScaled(2);
        }

        listener.onSnapshotStart(chanId, sequence, payload.count());
        for (int i = 0; i < payload.count(); i++) {
            splitOrder(i);
            listener.onSnapshotOrder(order.readLong(0), order.readScaled(1), order.readScaled(2));
        }
        listener.onSnapshotEnd();
    }

    private void splitOrder(int index) {
        if (!payload.isArray(index)) {
            throw error("Unexpected Bitfinex order");
        }
        order.split(buffer, payload.start(index), payload.length(index));
        requireOrder(order);
    }

    private void requireOrder(JsonFields fields) {
        if (fields.isObject() || fields.count() != ORDER_SIZE) {
            throw error("Unexpected Bitfinex order");
        }
    }

    private long instrumentId(int symbol) {
        for (int i = 0; i < symbols.length; i++) {
            if (message.textEquals(symbol, symbols[i])) {
                return instrumentIds[i];
            }
        }
        throw new IllegalStateException("Unknown Bitfinex symbol: " + text());
    }

    private int require(byte[] key) {
        int index = message.find(key);
        if (index < 0) {
            throw error("Missing " + new String(key, StandardCharsets.US_ASCII));
        }
        return index;
    }

    private BitfinexParseException error(String reason) {
        return new BitfinexParseException(reason + ": " + text());
    }

    private String text() {
        return buffer.getStringWithoutLengthAscii(offset, length);
    }

    private static byte[] ascii(String value) {
        return value.getBytes(StandardCharsets.US_ASCII);
    }
}
