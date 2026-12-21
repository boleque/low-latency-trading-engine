package com.hft.bitfinexconnector.marketdata;

import java.nio.charset.StandardCharsets;
import java.util.Map;
import java.util.Objects;

import org.agrona.DirectBuffer;

import com.hft.bitfinexconnector.BitfinexParseException;
import com.hft.bitfinexconnector.JsonParseException;
import com.hft.bitfinexconnector.JsonReader;

public final class BitfinexBookParser {

    private static final int OTHER_EVENT = 0;
    private static final int SUBSCRIBED_EVENT = 1;
    private static final int CONF_EVENT = 2;
    private static final int ERROR_EVENT = 3;
    private static final int MISSING = -1;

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
    private final JsonReader reader = new JsonReader();
    private DirectBuffer buffer;
    private int offset;
    private int length;
    private long orderId;
    private long price;
    private long amount;

    public BitfinexBookParser(Map<String, Long> instrumentIdsBySymbol, BitfinexBookListener listener) {
        this.symbols = new byte[instrumentIdsBySymbol.size()][];
        this.instrumentIds = new long[instrumentIdsBySymbol.size()];
        int i = 0;
        for (Map.Entry<String, Long> entry : instrumentIdsBySymbol.entrySet()) {
            symbols[i] = ascii(entry.getKey());
            instrumentIds[i] = entry.getValue();
            i++;
        }
        this.listener = Objects.requireNonNull(listener, "listener");
    }

    public void parse(DirectBuffer buffer, int offset, int length) {
        this.buffer = buffer;
        this.offset = offset;
        this.length = length;
        reader.wrap(buffer, offset, length);
        try {
            if (reader.isArray()) {
                parseChannelMessage();
            } else {
                parseEvent();
            }
            reader.expectEnd();
        } catch (JsonParseException e) {
            throw new BitfinexParseException(e.getMessage() + ": " + text(), e);
        }
    }

    private void parseChannelMessage() {
        reader.beginArray();
        long chanId = reader.readLong();

        if (reader.isText()) {
            reader.readText();
            if (!reader.textEquals(HEARTBEAT)) {
                throw error("Unsupported Bitfinex message");
            }
            long sequence = reader.readLong();
            reader.endArray();
            listener.onHeartbeat(chanId, sequence);
            return;
        }

        reader.beginArray();
        if (!reader.hasNext() || reader.isArray()) {
            parseSnapshot(chanId);
        } else {
            parseUpdate(chanId);
        }
    }

    private void parseUpdate(long chanId) {
        orderId = reader.readLong();
        price = reader.readScaled();
        amount = reader.readScaled();
        reader.endArray();
        long sequence = reader.readLong();
        reader.endArray();
        listener.onUpdate(chanId, sequence, orderId, price, amount);
    }

    private void parseSnapshot(long chanId) {
        int ordersStart = reader.position();
        int count = 0;
        while (reader.hasNext()) {
            readOrder();
            count++;
        }
        reader.endArray();
        long sequence = reader.readLong();
        reader.endArray();
        int messageEnd = reader.position();

        listener.onSnapshotStart(chanId, sequence, count);
        reader.position(ordersStart);
        for (int i = 0; i < count; i++) {
            readOrder();
            listener.onSnapshotOrder(orderId, price, amount);
        }
        listener.onSnapshotEnd();
        reader.position(messageEnd);
    }

    private void readOrder() {
        reader.beginArray();
        orderId = reader.readLong();
        price = reader.readScaled();
        amount = reader.readScaled();
        reader.endArray();
    }

    private void parseEvent() {
        int event = OTHER_EVENT;
        long chanId = MISSING;
        int symbol = MISSING;
        boolean rawBook = false;
        boolean ok = false;
        long flags = MISSING;
        long code = MISSING;
        int msgOffset = MISSING;
        int msgLength = 0;

        reader.beginObject();
        while (reader.hasNext()) {
            reader.readKey();
            if (reader.textEquals(EVENT)) {
                reader.readText();
                event = eventType();
            } else if (reader.textEquals(CHAN_ID)) {
                chanId = reader.readLong();
            } else if (reader.textEquals(SYMBOL)) {
                reader.readText();
                symbol = symbolIndex();
            } else if (reader.textEquals(PREC)) {
                reader.readText();
                rawBook = reader.textEquals(RAW_BOOK);
            } else if (reader.textEquals(STATUS)) {
                reader.readText();
                ok = reader.textEquals(OK);
            } else if (reader.textEquals(FLAGS)) {
                flags = reader.readLong();
            } else if (reader.textEquals(CODE)) {
                code = reader.readLong();
            } else if (reader.textEquals(MSG)) {
                reader.readText();
                msgOffset = reader.textOffset();
                msgLength = reader.textLength();
            } else {
                reader.skip();
            }
        }
        reader.endObject();

        switch (event) {
            case SUBSCRIBED_EVENT -> {
                if (!rawBook) {
                    throw error("Unsupported Bitfinex book precision");
                }
                if (chanId == MISSING) {
                    throw error("Missing chanId");
                }
                if (symbol == MISSING) {
                    throw new IllegalStateException("Unknown Bitfinex symbol: " + text());
                }
                listener.onSubscribed(chanId, instrumentIds[symbol]);
            }
            case CONF_EVENT -> {
                if (flags == MISSING) {
                    throw error("Missing flags");
                }
                listener.onConf(ok, flags);
            }
            case ERROR_EVENT -> {
                if (code == MISSING || msgOffset == MISSING) {
                    throw error("Missing code or msg");
                }
                listener.onError((int) code, buffer, msgOffset, msgLength);
            }
            default -> {
            }
        }
    }

    private int eventType() {
        if (reader.textEquals(SUBSCRIBED)) {
            return SUBSCRIBED_EVENT;
        }
        if (reader.textEquals(CONF)) {
            return CONF_EVENT;
        }
        if (reader.textEquals(ERROR)) {
            return ERROR_EVENT;
        }
        return OTHER_EVENT;
    }

    private int symbolIndex() {
        for (int i = 0; i < symbols.length; i++) {
            if (reader.textEquals(symbols[i])) {
                return i;
            }
        }
        return MISSING;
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
