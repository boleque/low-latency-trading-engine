package com.hft.bitfinexjsoncodec;

import org.agrona.DirectBuffer;

public final class JsonFields {

    private static final int SCALE = 8;
    private static final byte[] NULL = {'n', 'u', 'l', 'l'};
    private static final long[] POWERS_OF_TEN = {
            1L, 10L, 100L, 1_000L, 10_000L, 100_000L, 1_000_000L, 10_000_000L, 100_000_000L,
            1_000_000_000L, 10_000_000_000L, 100_000_000_000L, 1_000_000_000_000L,
            10_000_000_000_000L, 100_000_000_000_000L, 1_000_000_000_000_000L,
            10_000_000_000_000_000L, 100_000_000_000_000_000L, 1_000_000_000_000_000_000L
    };

    private final int[] starts;
    private final int[] ends;
    private final int[] keyStarts;
    private final int[] keyEnds;

    private DirectBuffer buffer;
    private int position;
    private int limit;
    private int count;
    private boolean object;

    public JsonFields(int capacity) {
        this.starts = new int[capacity];
        this.ends = new int[capacity];
        this.keyStarts = new int[capacity];
        this.keyEnds = new int[capacity];
    }

    public void split(DirectBuffer buffer, int offset, int length) {
        this.buffer = buffer;
        this.position = offset;
        this.limit = offset + length;
        this.count = 0;

        skipWhitespace();
        byte open = peek();
        if (open != '[' && open != '{') {
            throw new JsonParseException("Expected array or object");
        }
        object = open == '{';
        byte close = object ? (byte) '}' : (byte) ']';
        position++;

        skipWhitespace();
        if (peek() == close) {
            position++;
        } else {
            while (true) {
                if (count == starts.length) {
                    throw new JsonParseException("More than " + starts.length + " fields");
                }
                if (object) {
                    keyStarts[count] = position;
                    skipString();
                    keyEnds[count] = position;
                    skipWhitespace();
                    expect(':');
                    skipWhitespace();
                }
                starts[count] = position;
                skipValue();
                ends[count] = position;
                count++;

                skipWhitespace();
                byte next = peek();
                position++;
                if (next == close) {
                    break;
                }
                if (next != ',') {
                    throw new JsonParseException("Expected ',' or '" + (char) close + "'");
                }
                skipWhitespace();
            }
        }

        skipWhitespace();
        if (position != limit) {
            throw new JsonParseException("Unexpected data after end");
        }
    }

    public int count() {
        return count;
    }

    public boolean isObject() {
        return object;
    }

    public int find(byte[] key) {
        for (int i = 0; i < count; i++) {
            int keyStart = keyStarts[i] + 1;
            if (equalsAt(keyStart, keyEnds[i] - 1 - keyStart, key)) {
                return i;
            }
        }
        return -1;
    }

    public int start(int index) {
        return starts[checkIndex(index)];
    }

    public int length(int index) {
        checkIndex(index);
        return ends[index] - starts[index];
    }

    public boolean isNull(int index) {
        checkIndex(index);
        return equalsAt(starts[index], ends[index] - starts[index], NULL);
    }

    public boolean isArray(int index) {
        return buffer.getByte(starts[checkIndex(index)]) == '[';
    }

    public boolean isText(int index) {
        return buffer.getByte(starts[checkIndex(index)]) == '"';
    }

    public int textOffset(int index) {
        requireText(index);
        return starts[index] + 1;
    }

    public int textLength(int index) {
        requireText(index);
        return ends[index] - starts[index] - 2;
    }

    public boolean textEquals(int index, byte[] expected) {
        return isText(index) && equalsAt(starts[index] + 1, ends[index] - starts[index] - 2, expected);
    }

    public boolean textStartsWith(int index, byte[] prefix) {
        return isText(index)
                && ends[index] - starts[index] - 2 >= prefix.length
                && equalsAt(starts[index] + 1, prefix.length, prefix);
    }

    public long readLong(int index) {
        checkIndex(index);
        int at = starts[index];
        int end = ends[index];
        boolean negative = at < end && buffer.getByte(at) == '-';
        if (negative) {
            at++;
        }
        if (at == end) {
            throw new JsonParseException("Expected integer at field " + index);
        }
        long value = 0;
        for (; at < end; at++) {
            byte b = buffer.getByte(at);
            if (!isDigit(b)) {
                throw new JsonParseException("Expected integer at field " + index);
            }
            if (value > (Long.MAX_VALUE - 9) / 10) {
                throw new JsonParseException("Integer overflow at field " + index);
            }
            value = value * 10 + (b - '0');
        }
        return negative ? -value : value;
    }

    public long readScaled(int index) {
        checkIndex(index);
        int at = starts[index];
        int end = ends[index];
        boolean negative = at < end && buffer.getByte(at) == '-';
        if (negative) {
            at++;
        }

        long mantissa = 0;
        int exponent = 0;
        int digits = 0;
        boolean fraction = false;
        for (; at < end; at++) {
            byte b = buffer.getByte(at);
            if (isDigit(b)) {
                if (mantissa > (Long.MAX_VALUE - 9) / 10) {
                    throw new JsonParseException("Decimal overflow at field " + index);
                }
                mantissa = mantissa * 10 + (b - '0');
                if (fraction) {
                    exponent--;
                }
                digits++;
            } else if (b == '.' && !fraction) {
                fraction = true;
            } else {
                break;
            }
        }
        if (digits == 0) {
            throw new JsonParseException("Expected number at field " + index);
        }
        if (at < end) {
            byte b = buffer.getByte(at);
            if (b != 'e' && b != 'E') {
                throw new JsonParseException("Expected number at field " + index);
            }
            exponent += readExponent(at + 1, end, index);
        }

        int shift = exponent + SCALE;
        long scaled;
        if (shift >= 0) {
            if (shift >= POWERS_OF_TEN.length || mantissa > Long.MAX_VALUE / POWERS_OF_TEN[shift]) {
                throw new JsonParseException("Decimal overflow at field " + index);
            }
            scaled = mantissa * POWERS_OF_TEN[shift];
        } else if (-shift >= POWERS_OF_TEN.length) {
            if (mantissa != 0) {
                throw new JsonParseException("More than " + SCALE + " decimal places at field " + index);
            }
            scaled = 0;
        } else {
            long divisor = POWERS_OF_TEN[-shift];
            if (mantissa % divisor != 0) {
                throw new JsonParseException("More than " + SCALE + " decimal places at field " + index);
            }
            scaled = mantissa / divisor;
        }
        return negative ? -scaled : scaled;
    }

    private int readExponent(int at, int end, int index) {
        boolean negative = at < end && buffer.getByte(at) == '-';
        if (at < end && (buffer.getByte(at) == '-' || buffer.getByte(at) == '+')) {
            at++;
        }
        if (at == end || end - at > 3) {
            throw new JsonParseException("Invalid exponent at field " + index);
        }
        int value = 0;
        for (; at < end; at++) {
            byte b = buffer.getByte(at);
            if (!isDigit(b)) {
                throw new JsonParseException("Invalid exponent at field " + index);
            }
            value = value * 10 + (b - '0');
        }
        return negative ? -value : value;
    }

    private void skipValue() {
        byte b = peek();
        switch (b) {
            case '"' -> skipString();
            case '[', '{' -> skipContainer();
            default -> skipScalar();
        }
    }

    private void skipString() {
        if (peek() != '"') {
            throw new JsonParseException("Expected string");
        }
        position++;
        while (true) {
            if (position >= limit) {
                throw new JsonParseException("Unterminated string");
            }
            byte b = buffer.getByte(position);
            if (b == '"') {
                position++;
                return;
            }
            position += b == '\\' ? 2 : 1;
        }
    }

    private void skipContainer() {
        int depth = 0;
        do {
            if (position >= limit) {
                throw new JsonParseException("Unterminated container");
            }
            byte b = buffer.getByte(position);
            if (b == '"') {
                skipString();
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

    private void skipScalar() {
        int scalarStart = position;
        while (position < limit) {
            byte b = buffer.getByte(position);
            if (b == ',' || b == ']' || b == '}' || isWhitespace(b)) {
                break;
            }
            position++;
        }
        if (position == scalarStart) {
            throw new JsonParseException("Expected value");
        }
    }

    private void expect(char expected) {
        if (peek() != expected) {
            throw new JsonParseException("Expected '" + expected + "'");
        }
        position++;
    }

    private byte peek() {
        if (position >= limit) {
            throw new JsonParseException("Unexpected end of input");
        }
        return buffer.getByte(position);
    }

    private void skipWhitespace() {
        while (position < limit && isWhitespace(buffer.getByte(position))) {
            position++;
        }
    }

    private void requireText(int index) {
        if (!isText(index)) {
            throw new JsonParseException("Expected string at field " + index);
        }
    }

    private int checkIndex(int index) {
        if (index < 0 || index >= count) {
            throw new JsonParseException("No field " + index + ", count " + count);
        }
        return index;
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

    private static boolean isDigit(byte b) {
        return b >= '0' && b <= '9';
    }

    private static boolean isWhitespace(byte b) {
        return b == ' ' || b == '\n' || b == '\r' || b == '\t';
    }
}
