package com.hft.bitfinexconnector.out;

import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.Objects;

import org.agrona.DirectBuffer;

import com.hft.bitfinexconnector.BitfinexParseException;
import com.hft.bitfinexconnector.JsonParseException;
import com.hft.bitfinexconnector.JsonReader;

public final class BitfinexParser {

    private static final byte[] EVENT = ascii("event");
    private static final byte[] AUTH = ascii("auth");
    private static final byte[] STATUS = ascii("status");
    private static final byte[] OK = ascii("OK");
    private static final byte[] CODE = ascii("code");
    private static final byte[] MSG = ascii("msg");

    private final List<BitfinexInstrument> instruments;
    private final BitfinexListener listener;
    private final JsonReader reader = new JsonReader();

    public BitfinexParser(List<BitfinexInstrument> instruments, BitfinexListener listener) {
        this.instruments = List.copyOf(instruments);
        this.listener = Objects.requireNonNull(listener, "listener");
    }

    public void parse(DirectBuffer buffer, int offset, int length) {
        reader.wrap(buffer, offset, length);
        try {
            if (!reader.isArray()) {
                parseEvent(buffer, offset);
            }
        } catch (JsonParseException e) {
            throw new BitfinexParseException(
                    e.getMessage() + ": " + buffer.getStringWithoutLengthAscii(offset, length), e);
        }
    }

    private void parseEvent(DirectBuffer buffer, int offset) {
        boolean auth = false;
        boolean ok = false;
        int code = 0;
        int msgOffset = offset;
        int msgLength = 0;

        reader.beginObject();
        while (reader.hasNext()) {
            reader.readKey();
            if (reader.textEquals(EVENT)) {
                reader.readText();
                auth = reader.textEquals(AUTH);
            } else if (reader.textEquals(STATUS)) {
                reader.readText();
                ok = reader.textEquals(OK);
            } else if (reader.textEquals(CODE)) {
                code = (int) reader.readLong();
            } else if (reader.textEquals(MSG)) {
                reader.readText();
                msgOffset = reader.textOffset();
                msgLength = reader.textLength();
            } else {
                reader.skip();
            }
        }
        reader.endObject();

        if (auth) {
            listener.onAuth(ok, code, buffer, msgOffset, msgLength);
        }
    }

    private static byte[] ascii(String value) {
        return value.getBytes(StandardCharsets.US_ASCII);
    }
}
