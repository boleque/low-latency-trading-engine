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

    private static final byte[] NOTIFICATION = ascii("n");
    private static final byte[] ORDER_NEW = ascii("on");
    private static final byte[] ORDER_UPDATE = ascii("ou");
    private static final byte[] ORDER_CLOSED = ascii("oc");

    private static final byte[] NEW_ORDER_REQUEST = ascii("on-req");
    private static final byte[] UPDATE_ORDER_REQUEST = ascii("ou-req");
    private static final byte[] CANCEL_ORDER_REQUEST = ascii("oc-req");
    private static final byte[] SUCCESS = ascii("SUCCESS");

    private static final byte[] ACTIVE = ascii("ACTIVE");
    private static final byte[] EXECUTED = ascii("EXECUTED");
    private static final byte[] PARTIALLY_FILLED = ascii("PARTIALLY FILLED");
    private static final byte[] CANCELED = ascii("CANCELED");
    private static final byte[] INSUFFICIENT_MARGIN = ascii("INSUFFICIENT MARGIN");
    private static final byte[] RSN_DUST = ascii("RSN_DUST");
    private static final byte[] RSN_PAUSE = ascii("RSN_PAUSE");

    private static final int ORDER_ID = 0;
    private static final int ORDER_CID = 2;
    private static final int ORDER_SYMBOL = 3;
    private static final int ORDER_AMOUNT = 6;
    private static final int ORDER_AMOUNT_ORIG = 7;
    private static final int ORDER_STATUS = 13;
    private static final int ORDER_PRICE = 16;
    private static final int ORDER_PRICE_AVG = 17;

    private static final int NOTIFICATION_TYPE = 1;
    private static final int NOTIFICATION_INFO = 4;
    private static final int NOTIFICATION_STATUS = 6;
    private static final int NOTIFICATION_TEXT = 7;

    private static final long UNKNOWN_INSTRUMENT = -1;

    private final byte[][] symbols;
    private final long[] instrumentIds;
    private final BitfinexListener listener;
    private final JsonReader reader = new JsonReader();

    private DirectBuffer buffer;

    private long orderId;
    private long cid;
    private long instrumentId;
    private long amount;
    private long amountOrig;
    private OrderStatus status;
    private long price;
    private long priceAvg;

    public BitfinexParser(List<BitfinexInstrument> instruments, BitfinexListener listener) {
        this.symbols = new byte[instruments.size()][];
        this.instrumentIds = new long[instruments.size()];
        for (int i = 0; i < instruments.size(); i++) {
            symbols[i] = ascii(instruments.get(i).symbol());
            instrumentIds[i] = instruments.get(i).instrumentId();
        }
        this.listener = Objects.requireNonNull(listener, "listener");
    }

    public void parse(DirectBuffer buffer, int offset, int length) {
        this.buffer = buffer;
        reader.wrap(buffer, offset, length);
        try {
            if (reader.isArray()) {
                parseChannelMessage();
            } else {
                parseEvent(offset);
            }
        } catch (JsonParseException e) {
            throw new BitfinexParseException(
                    e.getMessage() + ": " + buffer.getStringWithoutLengthAscii(offset, length), e);
        }
    }

    private void parseEvent(int offset) {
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

    private void parseChannelMessage() {
        reader.beginArray();
        reader.readLong();
        if (!reader.hasNext() || !reader.isText()) {
            return;
        }
        reader.readText();
        if (reader.textEquals(NOTIFICATION)) {
            parseNotification();
        } else if (reader.textEquals(ORDER_NEW)) {
            parseOrderEvent(OrderEvent.NEW);
        } else if (reader.textEquals(ORDER_UPDATE)) {
            parseOrderEvent(OrderEvent.UPDATE);
        } else if (reader.textEquals(ORDER_CLOSED)) {
            parseOrderEvent(OrderEvent.CLOSED);
        }
    }

    private void parseOrderEvent(OrderEvent event) {
        readOrder();
        if (instrumentId == UNKNOWN_INSTRUMENT) {
            return;
        }
        listener.onOrder(event, orderId, cid, instrumentId, amount, amountOrig, status, price, priceAvg);
    }

    private void parseNotification() {
        NotificationType type = NotificationType.OTHER;
        boolean success = false;
        int textOffset = 0;
        int textLength = 0;
        orderId = 0;
        cid = 0;

        reader.beginArray();
        for (int index = 0; reader.hasNext(); index++) {
            if (index == NOTIFICATION_TYPE && reader.isText()) {
                reader.readText();
                type = notificationType();
            } else if (index == NOTIFICATION_INFO && type != NotificationType.OTHER && reader.isArray()) {
                readOrder();
            } else if (index == NOTIFICATION_STATUS && reader.isText()) {
                reader.readText();
                success = reader.textEquals(SUCCESS);
            } else if (index == NOTIFICATION_TEXT && reader.isText()) {
                reader.readText();
                textOffset = reader.textOffset();
                textLength = reader.textLength();
            } else {
                reader.skip();
            }
        }
        reader.endArray();

        listener.onNotification(type, success, orderId, cid, buffer, textOffset, textLength);
    }

    private void readOrder() {
        orderId = 0;
        cid = 0;
        instrumentId = UNKNOWN_INSTRUMENT;
        amount = 0;
        amountOrig = 0;
        status = null;
        price = 0;
        priceAvg = 0;

        reader.beginArray();
        for (int index = 0; reader.hasNext(); index++) {
            if (reader.isNull()) {
                reader.skip();
                continue;
            }
            switch (index) {
                case ORDER_ID -> orderId = reader.readLong();
                case ORDER_CID -> cid = reader.readLong();
                case ORDER_SYMBOL -> {
                    reader.readText();
                    instrumentId = instrumentId();
                }
                case ORDER_AMOUNT -> amount = reader.readScaled();
                case ORDER_AMOUNT_ORIG -> amountOrig = reader.readScaled();
                case ORDER_STATUS -> {
                    reader.readText();
                    status = orderStatus();
                }
                case ORDER_PRICE -> price = reader.readScaled();
                case ORDER_PRICE_AVG -> priceAvg = reader.readScaled();
                default -> reader.skip();
            }
        }
        reader.endArray();
    }

    private long instrumentId() {
        for (int i = 0; i < symbols.length; i++) {
            if (reader.textEquals(symbols[i])) {
                return instrumentIds[i];
            }
        }
        return UNKNOWN_INSTRUMENT;
    }

    private NotificationType notificationType() {
        if (reader.textEquals(NEW_ORDER_REQUEST)) {
            return NotificationType.NEW_ORDER;
        }
        if (reader.textEquals(UPDATE_ORDER_REQUEST)) {
            return NotificationType.UPDATE_ORDER;
        }
        if (reader.textEquals(CANCEL_ORDER_REQUEST)) {
            return NotificationType.CANCEL_ORDER;
        }
        return NotificationType.OTHER;
    }

    private OrderStatus orderStatus() {
        if (textStartsWith(ACTIVE)) {
            return OrderStatus.ACTIVE;
        }
        if (textStartsWith(EXECUTED)) {
            return OrderStatus.EXECUTED;
        }
        if (textStartsWith(PARTIALLY_FILLED)) {
            return OrderStatus.PARTIALLY_FILLED;
        }
        if (textStartsWith(INSUFFICIENT_MARGIN)) {
            return OrderStatus.INSUFFICIENT_MARGIN;
        }
        if (textStartsWith(RSN_DUST)) {
            return OrderStatus.RSN_DUST;
        }
        if (textStartsWith(RSN_PAUSE)) {
            return OrderStatus.RSN_PAUSE;
        }
        if (textContains(CANCELED)) {
            return OrderStatus.CANCELED;
        }
        throw new JsonParseException("Unknown order status at " + reader.textOffset());
    }

    private boolean textStartsWith(byte[] prefix) {
        return reader.textLength() >= prefix.length && regionEquals(reader.textOffset(), prefix);
    }

    private boolean textContains(byte[] part) {
        int last = reader.textOffset() + reader.textLength() - part.length;
        for (int start = reader.textOffset(); start <= last; start++) {
            if (regionEquals(start, part)) {
                return true;
            }
        }
        return false;
    }

    private boolean regionEquals(int start, byte[] expected) {
        for (int i = 0; i < expected.length; i++) {
            if (buffer.getByte(start + i) != expected[i]) {
                return false;
            }
        }
        return true;
    }

    private static byte[] ascii(String value) {
        return value.getBytes(StandardCharsets.US_ASCII);
    }
}
