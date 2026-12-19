package com.hft.gatewayout.acl.bitfinex;

import java.nio.charset.StandardCharsets;
import java.util.List;

import org.agrona.DirectBuffer;

public final class BitfinexParser {

    private static final long AUTH_CHANNEL_ID = 0;
    private static final int SCALE = 8;
    private static final int ORDER_MIN_SIZE = 18;
    private static final int TRADE_MIN_SIZE = 12;
    private static final int WALLET_MIN_SIZE = 5;
    private static final int NOTIFICATION_MIN_SIZE = 8;

    private static final byte[] EVENT = ascii("event");
    private static final byte[] STATUS = ascii("status");
    private static final byte[] MSG = ascii("msg");
    private static final byte[] CODE = ascii("code");
    private static final byte[] AUTH = ascii("auth");
    private static final byte[] ERROR = ascii("error");
    private static final byte[] OK = ascii("OK");
    private static final byte[] SUCCESS = ascii("SUCCESS");
    private static final byte[] EXCHANGE_WALLET = ascii("exchange");

    private static final byte[] HEARTBEAT = ascii("hb");
    private static final byte[] ORDER_SNAPSHOT = ascii("os");
    private static final byte[] ORDER_NEW = ascii("on");
    private static final byte[] ORDER_UPDATE = ascii("ou");
    private static final byte[] ORDER_CLOSED = ascii("oc");
    private static final byte[] TRADE_EXECUTED = ascii("te");
    private static final byte[] TRADE_UPDATED = ascii("tu");
    private static final byte[] WALLET_SNAPSHOT = ascii("ws");
    private static final byte[] WALLET_UPDATE = ascii("wu");
    private static final byte[] NOTIFICATION = ascii("n");
    private static final byte[] POSITION_SNAPSHOT = ascii("ps");
    private static final byte[] POSITION_NEW = ascii("pn");
    private static final byte[] POSITION_UPDATE = ascii("pu");
    private static final byte[] POSITION_CLOSED = ascii("pc");

    private static final byte[] NEW_ORDER_REQUEST = ascii("on-req");
    private static final byte[] UPDATE_ORDER_REQUEST = ascii("ou-req");
    private static final byte[] CANCEL_ORDER_REQUEST = ascii("oc-req");

    private static final byte[] STATUS_ACTIVE = ascii("ACTIVE");
    private static final byte[] STATUS_PARTIALLY_FILLED = ascii("PARTIALLY FILLED");
    private static final byte[] STATUS_EXECUTED = ascii("EXECUTED");
    private static final byte[] STATUS_CANCELED = ascii("CANCELED");
    private static final byte[] STATUS_INSUFFICIENT_MARGIN = ascii("INSUFFICIENT MARGIN");
    private static final byte[] STATUS_RSN_DUST = ascii("RSN_DUST");
    private static final byte[] STATUS_RSN_PAUSE = ascii("RSN_PAUSE");

    private static final byte[] NULL = ascii("null");
    private static final byte[] TRUE = ascii("true");
    private static final byte[] FALSE = ascii("false");

    private static final long[] POWERS_OF_TEN = {
            1L, 10L, 100L, 1_000L, 10_000L, 100_000L, 1_000_000L, 10_000_000L, 100_000_000L,
            1_000_000_000L, 10_000_000_000L, 100_000_000_000L, 1_000_000_000_000L,
            10_000_000_000_000L, 100_000_000_000_000L, 1_000_000_000_000_000L,
            10_000_000_000_000_000L, 100_000_000_000_000_000L, 1_000_000_000_000_000_000L
    };

    private final BitfinexListener listener;
    private final byte[][] symbols;
    private final long[] symbolInstrumentIds;
    private final byte[][] currencies;
    private final long[] currencyInstrumentIds;

    private DirectBuffer buffer;
    private int start;
    private int position;
    private int limit;

    private int stringOffset;
    private int stringLength;

    private long orderId;
    private long orderCid;
    private long orderInstrumentId;
    private long orderAmount;
    private long orderAmountOrig;
    private OrderStatus orderStatus;
    private long orderPrice;
    private long orderPriceAvg;

    public BitfinexParser(List<BitfinexInstrument> instruments, BitfinexListener listener) {
        this.listener = listener;
        int count = instruments.size();
        this.symbols = new byte[count][];
        this.symbolInstrumentIds = new long[count];
        this.currencies = new byte[count][];
        this.currencyInstrumentIds = new long[count];
        for (int i = 0; i < count; i++) {
            BitfinexInstrument instrument = instruments.get(i);
            symbols[i] = ascii(instrument.symbol());
            symbolInstrumentIds[i] = instrument.instrumentId();
            currencies[i] = ascii(instrument.baseCurrency());
            currencyInstrumentIds[i] = instrument.instrumentId();
        }
    }

    public void parse(DirectBuffer buffer, int offset, int length) {
        this.buffer = buffer;
        this.start = offset;
        this.position = offset;
        this.limit = offset + length;

        skipWhitespace();
        byte first = peek();
        if (first == '{') {
            parseEvent();
        } else if (first == '[') {
            parseChannelMessage();
        } else {
            throw error("Unexpected Bitfinex message");
        }
        skipWhitespace();
        if (position != limit) {
            throw error("Unexpected trailing data");
        }
    }

    private void parseEvent() {
        expect('{');
        boolean auth = false;
        boolean error = false;
        boolean success = false;
        int code = 0;
        int messageOffset = 0;
        int messageLength = 0;

        if (!tryConsume('}')) {
            do {
                readString();
                int keyOffset = stringOffset;
                int keyLength = stringLength;
                expect(':');
                if (equalsAt(keyOffset, keyLength, EVENT)) {
                    readString();
                    auth = stringEquals(AUTH);
                    error = stringEquals(ERROR);
                } else if (equalsAt(keyOffset, keyLength, STATUS)) {
                    readString();
                    success = stringEquals(OK);
                } else if (equalsAt(keyOffset, keyLength, MSG)) {
                    if (readNullableString()) {
                        messageOffset = stringOffset;
                        messageLength = stringLength;
                    }
                } else if (equalsAt(keyOffset, keyLength, CODE)) {
                    code = (int) readLong();
                } else {
                    skipValue();
                }
            } while (tryConsume(','));
            expect('}');
        }

        if (auth) {
            listener.onAuth(success, code, buffer, messageOffset, messageLength);
        } else if (error) {
            listener.onError(code, buffer, messageOffset, messageLength);
        }
    }

    private void parseChannelMessage() {
        expect('[');
        if (readLong() != AUTH_CHANNEL_ID) {
            throw error("Unexpected Bitfinex channel");
        }
        expect(',');
        readString();

        if (stringEquals(HEARTBEAT)) {
            expect(']');
            listener.onHeartbeat();
            return;
        }

        int typeOffset = stringOffset;
        int typeLength = stringLength;
        expect(',');
        if (equalsAt(typeOffset, typeLength, ORDER_SNAPSHOT)) {
            parseOrderSnapshot();
        } else if (equalsAt(typeOffset, typeLength, ORDER_NEW)) {
            parseOrder(OrderEvent.NEW);
        } else if (equalsAt(typeOffset, typeLength, ORDER_UPDATE)) {
            parseOrder(OrderEvent.UPDATE);
        } else if (equalsAt(typeOffset, typeLength, ORDER_CLOSED)) {
            parseOrder(OrderEvent.CLOSED);
        } else if (equalsAt(typeOffset, typeLength, TRADE_EXECUTED)) {
            parseTrade(TradeEvent.EXECUTED);
        } else if (equalsAt(typeOffset, typeLength, TRADE_UPDATED)) {
            parseTrade(TradeEvent.UPDATED);
        } else if (equalsAt(typeOffset, typeLength, WALLET_SNAPSHOT)) {
            parseWalletSnapshot();
        } else if (equalsAt(typeOffset, typeLength, WALLET_UPDATE)) {
            parseWallet();
        } else if (equalsAt(typeOffset, typeLength, NOTIFICATION)) {
            parseNotification();
        } else if (equalsAt(typeOffset, typeLength, POSITION_SNAPSHOT)
                || equalsAt(typeOffset, typeLength, POSITION_NEW)
                || equalsAt(typeOffset, typeLength, POSITION_UPDATE)
                || equalsAt(typeOffset, typeLength, POSITION_CLOSED)) {
            skipValue();
        } else {
            throw error("Unsupported Bitfinex message");
        }
        expect(']');
    }

    private void parseOrderSnapshot() {
        expect('[');
        listener.onOrderSnapshotStart();
        if (!tryConsume(']')) {
            do {
                parseOrder(OrderEvent.SNAPSHOT);
            } while (tryConsume(','));
            expect(']');
        }
        listener.onOrderSnapshotEnd();
    }

    private void parseOrder(OrderEvent event) {
        readOrder(false);
        listener.onOrder(event, orderId, orderCid, orderInstrumentId,
                orderAmount, orderAmountOrig, orderStatus, orderPrice, orderPriceAvg);
    }

    private void readOrder(boolean nullableId) {
        expect('[');
        int index = 0;
        if (!tryConsume(']')) {
            do {
                switch (index) {
                    case 0 -> orderId = nullableId ? readNullableLong() : readLong();
                    case 2 -> orderCid = readLong();
                    case 3 -> orderInstrumentId = readSymbol();
                    case 6 -> orderAmount = readScaled();
                    case 7 -> orderAmountOrig = readScaled();
                    case 13 -> orderStatus = readOrderStatus();
                    case 16 -> orderPrice = readScaled();
                    case 17 -> orderPriceAvg = readScaled();
                    default -> skipValue();
                }
                index++;
            } while (tryConsume(','));
            expect(']');
        }
        if (index < ORDER_MIN_SIZE) {
            throw error("Bitfinex order has " + index + " fields, expected at least " + ORDER_MIN_SIZE);
        }
    }

    private void parseTrade(TradeEvent event) {
        expect('[');
        long tradeId = 0;
        long instrumentId = 0;
        long tradeOrderId = 0;
        long execAmount = 0;
        long execPrice = 0;
        boolean maker = false;
        long fee = 0;
        long cid = 0;
        int index = 0;
        if (!tryConsume(']')) {
            do {
                switch (index) {
                    case 0 -> tradeId = readLong();
                    case 1 -> instrumentId = readSymbol();
                    case 3 -> tradeOrderId = readLong();
                    case 4 -> execAmount = readScaled();
                    case 5 -> execPrice = readScaled();
                    case 8 -> maker = readLong() == 1;
                    case 9 -> fee = readNullableScaled();
                    case 11 -> cid = readLong();
                    default -> skipValue();
                }
                index++;
            } while (tryConsume(','));
            expect(']');
        }
        if (index < TRADE_MIN_SIZE) {
            throw error("Bitfinex trade has " + index + " fields, expected at least " + TRADE_MIN_SIZE);
        }
        listener.onTrade(event, tradeId, tradeOrderId, cid, instrumentId, execAmount, execPrice, maker, fee);
    }

    private void parseWalletSnapshot() {
        expect('[');
        listener.onWalletSnapshotStart();
        if (!tryConsume(']')) {
            do {
                parseWallet();
            } while (tryConsume(','));
            expect(']');
        }
        listener.onWalletSnapshotEnd();
    }

    private void parseWallet() {
        expect('[');
        boolean exchange = false;
        long instrumentId = -1;
        long balance = 0;
        int index = 0;
        if (!tryConsume(']')) {
            do {
                switch (index) {
                    case 0 -> {
                        readString();
                        exchange = stringEquals(EXCHANGE_WALLET);
                    }
                    case 1 -> {
                        readString();
                        instrumentId = findInstrument(currencies, currencyInstrumentIds);
                    }
                    case 2 -> balance = readScaled();
                    default -> skipValue();
                }
                index++;
            } while (tryConsume(','));
            expect(']');
        }
        if (index < WALLET_MIN_SIZE) {
            throw error("Bitfinex wallet has " + index + " fields, expected at least " + WALLET_MIN_SIZE);
        }
        if (exchange && instrumentId >= 0) {
            listener.onWallet(instrumentId, balance);
        }
    }

    private void parseNotification() {
        expect('[');
        NotificationType type = NotificationType.OTHER;
        boolean success = false;
        boolean hasOrder = false;
        int textOffset = 0;
        int textLength = 0;
        int index = 0;
        if (!tryConsume(']')) {
            do {
                switch (index) {
                    case 1 -> {
                        readString();
                        type = notificationType();
                    }
                    case 4 -> {
                        skipWhitespace();
                        if (type != NotificationType.OTHER && peek() == '[') {
                            readOrder(true);
                            hasOrder = true;
                        } else {
                            skipValue();
                        }
                    }
                    case 6 -> {
                        readString();
                        success = stringEquals(SUCCESS);
                    }
                    case 7 -> {
                        if (readNullableString()) {
                            textOffset = stringOffset;
                            textLength = stringLength;
                        }
                    }
                    default -> skipValue();
                }
                index++;
            } while (tryConsume(','));
            expect(']');
        }
        if (index < NOTIFICATION_MIN_SIZE) {
            throw error("Bitfinex notification has " + index + " fields, expected at least " + NOTIFICATION_MIN_SIZE);
        }
        listener.onNotification(type, success,
                hasOrder ? orderId : 0,
                hasOrder ? orderCid : 0,
                buffer, textOffset, textLength);
    }

    private NotificationType notificationType() {
        if (stringEquals(NEW_ORDER_REQUEST)) {
            return NotificationType.NEW_ORDER;
        }
        if (stringEquals(UPDATE_ORDER_REQUEST)) {
            return NotificationType.UPDATE_ORDER;
        }
        if (stringEquals(CANCEL_ORDER_REQUEST)) {
            return NotificationType.CANCEL_ORDER;
        }
        return NotificationType.OTHER;
    }

    private OrderStatus readOrderStatus() {
        readString();
        if (stringStartsWith(STATUS_ACTIVE)) {
            return OrderStatus.ACTIVE;
        }
        if (stringStartsWith(STATUS_PARTIALLY_FILLED)) {
            return OrderStatus.PARTIALLY_FILLED;
        }
        if (stringStartsWith(STATUS_EXECUTED)) {
            return OrderStatus.EXECUTED;
        }
        if (stringStartsWith(STATUS_CANCELED)) {
            return OrderStatus.CANCELED;
        }
        if (stringStartsWith(STATUS_INSUFFICIENT_MARGIN)) {
            return OrderStatus.INSUFFICIENT_MARGIN;
        }
        if (stringStartsWith(STATUS_RSN_DUST)) {
            return OrderStatus.RSN_DUST;
        }
        if (stringStartsWith(STATUS_RSN_PAUSE)) {
            return OrderStatus.RSN_PAUSE;
        }
        throw error("Unsupported Bitfinex order status");
    }

    private long readSymbol() {
        readString();
        long instrumentId = findInstrument(symbols, symbolInstrumentIds);
        if (instrumentId < 0) {
            throw error("Unknown Bitfinex symbol");
        }
        return instrumentId;
    }

    private long findInstrument(byte[][] names, long[] instrumentIds) {
        for (int i = 0; i < names.length; i++) {
            if (stringEquals(names[i])) {
                return instrumentIds[i];
            }
        }
        return -1;
    }

    private long readLong() {
        skipWhitespace();
        boolean negative = tryConsume('-');
        int digitsStart = position;
        long value = 0;
        while (position < limit && isDigit(buffer.getByte(position))) {
            if (value > (Long.MAX_VALUE - 9) / 10) {
                throw error("Integer overflow");
            }
            value = value * 10 + (buffer.getByte(position) - '0');
            position++;
        }
        if (position == digitsStart) {
            throw error("Expected integer");
        }
        if (position < limit && isNumberPart(buffer.getByte(position))) {
            throw error("Expected integer");
        }
        return negative ? -value : value;
    }

    private long readNullableLong() {
        skipWhitespace();
        if (peek() == 'n') {
            expectLiteral(NULL);
            return 0;
        }
        return readLong();
    }

    private long readScaled() {
        skipWhitespace();
        boolean negative = tryConsume('-');
        long mantissa = 0;
        int exponent = 0;
        int digits = 0;
        boolean fraction = false;
        while (position < limit) {
            byte b = buffer.getByte(position);
            if (isDigit(b)) {
                if (mantissa > (Long.MAX_VALUE - 9) / 10) {
                    throw error("Decimal overflow");
                }
                mantissa = mantissa * 10 + (b - '0');
                if (fraction) {
                    exponent--;
                }
                digits++;
                position++;
            } else if (b == '.' && !fraction) {
                fraction = true;
                position++;
            } else {
                break;
            }
        }
        if (digits == 0) {
            throw error("Expected number");
        }
        if (position < limit && (buffer.getByte(position) == 'e' || buffer.getByte(position) == 'E')) {
            position++;
            exponent += (int) readExponent();
        }

        int shift = exponent + SCALE;
        long scaled;
        if (shift >= 0) {
            if (shift >= POWERS_OF_TEN.length || mantissa > Long.MAX_VALUE / POWERS_OF_TEN[shift]) {
                throw error("Decimal overflow");
            }
            scaled = mantissa * POWERS_OF_TEN[shift];
        } else {
            if (-shift >= POWERS_OF_TEN.length) {
                if (mantissa != 0) {
                    throw error("More than " + SCALE + " decimal places");
                }
                scaled = 0;
            } else {
                long divisor = POWERS_OF_TEN[-shift];
                if (mantissa % divisor != 0) {
                    throw error("More than " + SCALE + " decimal places");
                }
                scaled = mantissa / divisor;
            }
        }
        return negative ? -scaled : scaled;
    }

    private long readExponent() {
        boolean negative = tryConsume('-');
        if (!negative) {
            tryConsume('+');
        }
        int digitsStart = position;
        long value = 0;
        while (position < limit && isDigit(buffer.getByte(position)) && value < 1000) {
            value = value * 10 + (buffer.getByte(position) - '0');
            position++;
        }
        if (position == digitsStart || (position < limit && isDigit(buffer.getByte(position)))) {
            throw error("Invalid exponent");
        }
        return negative ? -value : value;
    }

    private long readNullableScaled() {
        skipWhitespace();
        if (peek() == 'n') {
            expectLiteral(NULL);
            return 0;
        }
        return readScaled();
    }

    private void readString() {
        skipWhitespace();
        expect('"');
        stringOffset = position;
        while (true) {
            if (position >= limit) {
                throw error("Unterminated string");
            }
            byte b = buffer.getByte(position);
            if (b == '"') {
                break;
            }
            position += b == '\\' ? 2 : 1;
        }
        stringLength = position - stringOffset;
        position++;
    }

    private boolean readNullableString() {
        skipWhitespace();
        if (peek() == 'n') {
            expectLiteral(NULL);
            return false;
        }
        readString();
        return true;
    }

    private void skipValue() {
        skipWhitespace();
        byte b = peek();
        switch (b) {
            case '"' -> readString();
            case '[', '{' -> skipContainer();
            case 'n' -> expectLiteral(NULL);
            case 't' -> expectLiteral(TRUE);
            case 'f' -> expectLiteral(FALSE);
            default -> skipNumber();
        }
    }

    private void skipContainer() {
        int depth = 0;
        do {
            if (position >= limit) {
                throw error("Unterminated container");
            }
            byte b = buffer.getByte(position);
            if (b == '"') {
                readString();
                continue;
            }
            if (b == '[' || b == '{') {
                depth++;
            } else if (b == ']' || b == '}') {
                depth--;
            }
            position++;
        } while (depth > 0);
    }

    private void skipNumber() {
        int numberStart = position;
        while (position < limit && isNumberPart(buffer.getByte(position))) {
            position++;
        }
        if (position == numberStart) {
            throw error("Unexpected value");
        }
    }

    private void expectLiteral(byte[] literal) {
        if (limit - position < literal.length || !equalsAt(position, literal.length, literal)) {
            throw error("Unexpected value");
        }
        position += literal.length;
    }

    private void expect(char expected) {
        skipWhitespace();
        if (position >= limit || buffer.getByte(position) != expected) {
            throw error("Expected '" + expected + "'");
        }
        position++;
    }

    private boolean tryConsume(char expected) {
        skipWhitespace();
        if (position < limit && buffer.getByte(position) == expected) {
            position++;
            return true;
        }
        return false;
    }

    private byte peek() {
        if (position >= limit) {
            throw error("Unexpected end of message");
        }
        return buffer.getByte(position);
    }

    private void skipWhitespace() {
        while (position < limit) {
            byte b = buffer.getByte(position);
            if (b != ' ' && b != '\n' && b != '\r' && b != '\t') {
                return;
            }
            position++;
        }
    }

    private boolean stringEquals(byte[] expected) {
        return equalsAt(stringOffset, stringLength, expected);
    }

    private boolean stringStartsWith(byte[] prefix) {
        return stringLength >= prefix.length && equalsAt(stringOffset, prefix.length, prefix);
    }

    private boolean equalsAt(int offset, int length, byte[] expected) {
        if (length != expected.length) {
            return false;
        }
        for (int i = 0; i < length; i++) {
            if (buffer.getByte(offset + i) != expected[i]) {
                return false;
            }
        }
        return true;
    }

    private BitfinexParseException error(String reason) {
        return new BitfinexParseException(reason + " at " + (position - start) + ": "
                + buffer.getStringWithoutLengthUtf8(start, limit - start));
    }

    private static boolean isDigit(byte b) {
        return b >= '0' && b <= '9';
    }

    private static boolean isNumberPart(byte b) {
        return isDigit(b) || b == '-' || b == '+' || b == '.' || b == 'e' || b == 'E';
    }

    private static byte[] ascii(String value) {
        return value.getBytes(StandardCharsets.US_ASCII);
    }
}
