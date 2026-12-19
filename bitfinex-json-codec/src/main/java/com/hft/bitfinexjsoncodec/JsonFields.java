package com.hft.bitfinexjsoncodec;

import org.agrona.DirectBuffer;

/**
 * Splits a JSON array or object into its top-level fields without allocating.
 * <p>
 * {@link #split} records where each field starts and ends in the buffer; nested arrays and objects
 * are only skipped, and values are converted only when read. To read a nested container, pass its
 * {@link #start} and {@link #length} to another instance.
 */
public final class JsonFields {

    /** Number of decimal places kept by {@link #readScaled}. */
    private static final int SCALE = 8;
    /** Bytes of the {@code null} literal. */
    private static final byte[] NULL = {'n', 'u', 'l', 'l'};
    /** Powers of ten from 10^0 to 10^18, the largest that fits in a {@code long}. */
    private static final long[] POWERS_OF_TEN = {
            1L, 10L, 100L, 1_000L, 10_000L, 100_000L, 1_000_000L, 10_000_000L, 100_000_000L,
            1_000_000_000L, 10_000_000_000L, 100_000_000_000L, 1_000_000_000_000L,
            10_000_000_000_000L, 100_000_000_000_000L, 1_000_000_000_000_000L,
            10_000_000_000_000_000L, 100_000_000_000_000_000L, 1_000_000_000_000_000_000L
    };

    /** Offset of the first byte of each field value. */
    private final int[] starts;
    /** Offset just past the last byte of each field value. */
    private final int[] ends;
    /** Offset of the opening quote of each key; used only for objects. */
    private final int[] keyStarts;
    /** Offset just past the closing quote of each key; used only for objects. */
    private final int[] keyEnds;

    /** Buffer of the message being split. */
    private DirectBuffer buffer;
    /** Offset of the byte currently being scanned. */
    private int position;
    /** Offset just past the end of the message. */
    private int limit;
    /** Number of fields found by the last {@link #split}. */
    private int count;
    /** Whether the last split message is an object rather than an array. */
    private boolean object;

    /**
     * Creates an instance that can hold up to {@code capacity} fields.
     *
     * @param capacity maximum number of top-level fields in one message
     */
    public JsonFields(int capacity) {
        this.starts = new int[capacity];
        this.ends = new int[capacity];
        this.keyStarts = new int[capacity];
        this.keyEnds = new int[capacity];
    }

    /**
     * Records the bounds of every top-level field of the array or object in the given range.
     *
     * @param buffer buffer holding the message
     * @param offset offset of the first byte of the message
     * @param length length of the message in bytes
     * @throws JsonParseException if the message is malformed or has more fields than the capacity
     */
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

    /**
     * Returns the number of fields found by the last {@link #split}.
     *
     * @return number of fields
     */
    public int count() {
        return count;
    }

    /**
     * Returns whether the last split message is an object.
     *
     * @return {@code true} for an object, {@code false} for an array
     */
    public boolean isObject() {
        return object;
    }

    /**
     * Finds the field with the given key in an object.
     *
     * @param key key in ASCII, without quotes
     * @return index of the field, or {@code -1} if there is no such key
     */
    public int find(byte[] key) {
        for (int i = 0; i < count; i++) {
            int keyStart = keyStarts[i] + 1;
            if (equalsAt(keyStart, keyEnds[i] - 1 - keyStart, key)) {
                return i;
            }
        }
        return -1;
    }

    /**
     * Returns the offset of the first byte of a field value.
     *
     * @param index field index
     * @return offset in the buffer
     */
    public int start(int index) {
        return starts[checkIndex(index)];
    }

    /**
     * Returns the length of a field value in bytes.
     *
     * @param index field index
     * @return length in bytes
     */
    public int length(int index) {
        checkIndex(index);
        return ends[index] - starts[index];
    }

    /**
     * Returns whether a field is {@code null}.
     *
     * @param index field index
     * @return {@code true} if the value is {@code null}
     */
    public boolean isNull(int index) {
        checkIndex(index);
        return equalsAt(starts[index], ends[index] - starts[index], NULL);
    }

    /**
     * Returns whether a field is an array.
     *
     * @param index field index
     * @return {@code true} if the value is an array
     */
    public boolean isArray(int index) {
        return buffer.getByte(starts[checkIndex(index)]) == '[';
    }

    /**
     * Returns whether a field is a string.
     *
     * @param index field index
     * @return {@code true} if the value is a string
     */
    public boolean isText(int index) {
        return buffer.getByte(starts[checkIndex(index)]) == '"';
    }

    /**
     * Returns the offset of the first character of a string field, after the opening quote.
     *
     * @param index field index
     * @return offset in the buffer
     * @throws JsonParseException if the field is not a string
     */
    public int textOffset(int index) {
        requireText(index);
        return starts[index] + 1;
    }

    /**
     * Returns the length of a string field without quotes; escape sequences are not decoded.
     *
     * @param index field index
     * @return length in bytes
     * @throws JsonParseException if the field is not a string
     */
    public int textLength(int index) {
        requireText(index);
        return ends[index] - starts[index] - 2;
    }

    /**
     * Returns whether a field is a string equal to the given bytes.
     *
     * @param index field index
     * @param expected expected text in ASCII, without quotes
     * @return {@code true} if the field is a string with exactly this text
     */
    public boolean textEquals(int index, byte[] expected) {
        return isText(index) && equalsAt(starts[index] + 1, ends[index] - starts[index] - 2, expected);
    }

    /**
     * Returns whether a field is a string starting with the given bytes.
     *
     * @param index field index
     * @param prefix expected prefix in ASCII
     * @return {@code true} if the field is a string with this prefix
     */
    public boolean textStartsWith(int index, byte[] prefix) {
        return isText(index)
                && ends[index] - starts[index] - 2 >= prefix.length
                && equalsAt(starts[index] + 1, prefix.length, prefix);
    }

    /**
     * Reads a field as an integer.
     *
     * @param index field index
     * @return value of the field
     * @throws JsonParseException if the field is not an integer or does not fit in a {@code long}
     */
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

    /**
     * Reads a decimal field as a {@code long} scaled by 10^8, e.g. {@code 95000.5} becomes {@code 9500050000000}.
     *
     * @param index field index
     * @return value multiplied by 10^8
     * @throws JsonParseException if the field is not a number, has more than 8 significant decimal places
     *         or does not fit in a {@code long}
     */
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

    /**
     * Reads the exponent part of a number, after {@code e} or {@code E}.
     *
     * @param at offset of the first byte after {@code e}
     * @param end offset just past the end of the field
     * @param index field index, for error messages
     * @return exponent value
     */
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

    /** Moves the position past the value at the current position. */
    private void skipValue() {
        byte b = peek();
        switch (b) {
            case '"' -> skipString();
            case '[', '{' -> skipContainer();
            default -> skipScalar();
        }
    }

    /** Moves the position past a string, including escaped quotes inside it. */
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

    /** Moves the position past an array or object, including everything nested in it. */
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

    /** Moves the position past a number or literal, up to a delimiter or whitespace. */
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

    /**
     * Moves the position past the expected character.
     *
     * @param expected character that must be at the current position
     * @throws JsonParseException if another character or the end of the message is found
     */
    private void expect(char expected) {
        if (peek() != expected) {
            throw new JsonParseException("Expected '" + expected + "'");
        }
        position++;
    }

    /**
     * Returns the byte at the current position without moving it.
     *
     * @return current byte
     * @throws JsonParseException if the end of the message is reached
     */
    private byte peek() {
        if (position >= limit) {
            throw new JsonParseException("Unexpected end of input");
        }
        return buffer.getByte(position);
    }

    /** Moves the position past spaces, tabs and line breaks. */
    private void skipWhitespace() {
        while (position < limit && isWhitespace(buffer.getByte(position))) {
            position++;
        }
    }

    /**
     * Checks that a field is a string.
     *
     * @param index field index
     * @throws JsonParseException if the field is not a string
     */
    private void requireText(int index) {
        if (!isText(index)) {
            throw new JsonParseException("Expected string at field " + index);
        }
    }

    /**
     * Checks that a field index is within the fields found by the last {@link #split}.
     *
     * @param index field index
     * @return the same index
     * @throws JsonParseException if the index is out of range
     */
    private int checkIndex(int index) {
        if (index < 0 || index >= count) {
            throw new JsonParseException("No field " + index + ", count " + count);
        }
        return index;
    }

    /**
     * Compares a range of the buffer with the given bytes.
     *
     * @param offset offset of the range
     * @param length length of the range
     * @param expected bytes to compare with
     * @return {@code true} if the range has the same bytes
     */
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

    /**
     * Returns whether the byte is an ASCII digit.
     *
     * @param b byte to check
     * @return {@code true} for {@code 0} to {@code 9}
     */
    private static boolean isDigit(byte b) {
        return b >= '0' && b <= '9';
    }

    /**
     * Returns whether the byte is a space, tab or line break.
     *
     * @param b byte to check
     * @return {@code true} for whitespace
     */
    private static boolean isWhitespace(byte b) {
        return b == ' ' || b == '\n' || b == '\r' || b == '\t';
    }
}
