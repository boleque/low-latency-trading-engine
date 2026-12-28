package com.hft.bitfinexconnector;

import org.agrona.DirectBuffer;

public final class JsonReader {

    private static final int SCALE = 8;
    private static final long[] POWERS_OF_TEN = {
            1L, 10L, 100L, 1_000L, 10_000L, 100_000L, 1_000_000L, 10_000_000L, 100_000_000L,
            1_000_000_000L, 10_000_000_000L, 100_000_000_000L, 1_000_000_000_000L,
            10_000_000_000_000L, 100_000_000_000_000L, 1_000_000_000_000_000L,
            10_000_000_000_000_000L, 100_000_000_000_000_000L, 1_000_000_000_000_000_000L
    };

    private DirectBuffer buffer;
    private int position;
    private int limit;
    private int textOffset;
    private int textLength;

    public void wrap(DirectBuffer buffer, int offset, int length) {
        this.buffer = buffer;
        this.position = offset;
        this.limit = offset + length;
    }

    public int position() {
        return position;
    }

    public void position(int position) {
        this.position = position;
    }

    public void beginArray() {
        expect('[');
    }

    public void endArray() {
        expect(']');
        afterValue();
    }

    public void beginObject() {
        expect('{');
    }

    public void endObject() {
        expect('}');
        afterValue();
    }

    public boolean hasNext() {
        byte b = peek();
        return b != ']' && b != '}';
    }

    public boolean isArray() {
        return peek() == '[';
    }

    public boolean isText() {
        return peek() == '"';
    }

    public boolean isNull() {
        return peek() == 'n';
    }

    public long readLong() {
        skipWhitespace();
        boolean negative = consume('-');
        long value = 0;
        int digits = 0;
        while (position < limit && isDigit(buffer.getByte(position))) {
            value = Math.addExact(Math.multiplyExact(value, 10), buffer.getByte(position++) - '0');
            digits++;
        }
        if (digits == 0) {
            throw new JsonParseException("Expected number at " + position);
        }
        afterValue();
        return negative ? -value : value;
    }

    public long readScaled() {
        skipWhitespace();
        boolean negative = consume('-');
        long mantissa = 0;
        int digits = 0;
        int decimals = 0;
        while (position < limit && isDigit(buffer.getByte(position))) {
            mantissa = Math.addExact(Math.multiplyExact(mantissa, 10), buffer.getByte(position++) - '0');
            digits++;
        }
        if (consume('.')) {
            while (position < limit && isDigit(buffer.getByte(position))) {
                mantissa = Math.addExact(Math.multiplyExact(mantissa, 10), buffer.getByte(position++) - '0');
                digits++;
                decimals++;
            }
        }
        if (digits == 0) {
            throw new JsonParseException("Expected number at " + position);
        }
        int exponent = consume('e') || consume('E') ? readExponent() : 0;
        int shift = SCALE - decimals + exponent;
        if (shift > 18 || shift < -18) {
            throw new JsonParseException("Number out of range at " + position);
        }
        long value;
        if (shift >= 0) {
            value = Math.multiplyExact(mantissa, POWERS_OF_TEN[shift]);
        } else {
            long divisor = POWERS_OF_TEN[-shift];
            if (mantissa % divisor != 0) {
                throw new JsonParseException("More than " + SCALE + " decimals at " + position);
            }
            value = mantissa / divisor;
        }
        afterValue();
        return negative ? -value : value;
    }

    public void readText() {
        readTextBody();
        afterValue();
    }

    public void readKey() {
        readTextBody();
        expect(':');
    }

    public boolean textEquals(byte[] expected) {
        if (textLength != expected.length) {
            return false;
        }
        for (int i = 0; i < textLength; i++) {
            if (buffer.getByte(textOffset + i) != expected[i]) {
                return false;
            }
        }
        return true;
    }

    public int textOffset() {
        return textOffset;
    }

    public int textLength() {
        return textLength;
    }

    public void skip() {
        byte b = peek();
        if (b == '"') {
            readText();
            return;
        }
        if (b == '[' || b == '{') {
            skipContainer();
        } else {
            while (position < limit && !isEndOfScalar(buffer.getByte(position))) {
                position++;
            }
        }
        afterValue();
    }

    private void readTextBody() {
        expect('"');
        textOffset = position;
        while (true) {
            byte b = next();
            if (b == '\\') {
                next();
            } else if (b == '"') {
                break;
            }
        }
        textLength = position - 1 - textOffset;
    }

    private void skipContainer() {
        int depth = 0;
        do {
            byte b = next();
            if (b == '"') {
                skipTextBody();
            } else if (b == '[' || b == '{') {
                depth++;
            } else if (b == ']' || b == '}') {
                depth--;
            }
        } while (depth > 0);
    }

    private void skipTextBody() {
        while (true) {
            byte b = next();
            if (b == '\\') {
                next();
            } else if (b == '"') {
                return;
            }
        }
    }

    private int readExponent() {
        boolean negative = consume('-');
        if (!negative) {
            consume('+');
        }
        int value = 0;
        int digits = 0;
        while (position < limit && isDigit(buffer.getByte(position))) {
            value = value * 10 + buffer.getByte(position++) - '0';
            if (value > 100) {
                throw new JsonParseException("Exponent out of range at " + position);
            }
            digits++;
        }
        if (digits == 0) {
            throw new JsonParseException("Expected exponent at " + position);
        }
        return negative ? -value : value;
    }

    public void expectEnd() {
        skipWhitespace();
        if (position != limit) {
            throw new JsonParseException("Unexpected data after end at " + position);
        }
    }

    private void afterValue() {
        skipWhitespace();
        if (position == limit || consume(',')) {
            return;
        }
        byte b = buffer.getByte(position);
        if (b != ']' && b != '}') {
            throw new JsonParseException("Expected ',' or end of container at " + position);
        }
    }

    private void expect(char expected) {
        if (next() != expected) {
            throw new JsonParseException("Expected '" + expected + "' at " + (position - 1));
        }
    }

    private boolean consume(char expected) {
        if (position < limit && buffer.getByte(position) == expected) {
            position++;
            return true;
        }
        return false;
    }

    private byte peek() {
        skipWhitespace();
        if (position >= limit) {
            throw new JsonParseException("Unexpected end of input");
        }
        return buffer.getByte(position);
    }

    private byte next() {
        byte b = peek();
        position++;
        return b;
    }

    private void skipWhitespace() {
        while (position < limit && isWhitespace(buffer.getByte(position))) {
            position++;
        }
    }

    private static boolean isEndOfScalar(byte b) {
        return b == ',' || b == ']' || b == '}' || isWhitespace(b);
    }

    private static boolean isDigit(byte b) {
        return b >= '0' && b <= '9';
    }

    private static boolean isWhitespace(byte b) {
        return b == ' ' || b == '\t' || b == '\n' || b == '\r';
    }
}
