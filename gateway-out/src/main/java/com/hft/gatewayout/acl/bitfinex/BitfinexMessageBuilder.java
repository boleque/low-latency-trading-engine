package com.hft.gatewayout.acl.bitfinex;

import java.nio.charset.StandardCharsets;
import java.util.List;

import org.agrona.MutableDirectBuffer;
import org.agrona.collections.Long2ObjectHashMap;

public final class BitfinexMessageBuilder {

    public static final int POST_ONLY_FLAG = 4096;

    private static final int SCALE = 8;
    private static final long SCALE_FACTOR = 100_000_000L;

    private static final byte[] COMMAND_PREFIX = ascii("[0,\"");
    private static final byte[] COMMAND_SUFFIX = ascii("\",null,{");
    private static final byte[] MESSAGE_END = ascii("}]");
    private static final byte[] CID = ascii("\"cid\":");
    private static final byte[] TYPE_EXCHANGE_LIMIT = ascii(",\"type\":\"EXCHANGE LIMIT\"");
    private static final byte[] SYMBOL = ascii(",\"symbol\":\"");
    private static final byte[] AMOUNT = ascii("\",\"amount\":\"");
    private static final byte[] PRICE = ascii("\",\"price\":\"");
    private static final byte[] FLAGS = ascii("\",\"flags\":");
    private static final byte[] ID = ascii("\"id\":");

    private final Long2ObjectHashMap<byte[]> symbolsByInstrumentId = new Long2ObjectHashMap<>();

    public BitfinexMessageBuilder(List<BitfinexInstrument> instruments) {
        for (BitfinexInstrument instrument : instruments) {
            symbolsByInstrumentId.put(instrument.instrumentId(), ascii(instrument.symbol()));
        }
    }

    /**
     * Builds the auth message as a String, not into a buffer like the order commands: it is sent once per
     * connection, right after the handshake, so it is not on the hot path and allocation does not matter.
     */
    public String auth(String apiKey, AuthSignature signature, int dms, List<String> filter) {
        return "{\"event\":\"auth\",\"apiKey\":\"" + apiKey
                + "\",\"authSig\":\"" + signature.signature()
                + "\",\"authNonce\":\"" + signature.nonce()
                + "\",\"authPayload\":\"" + signature.payload()
                + "\",\"dms\":" + dms
                + ",\"filter\":[\"" + String.join("\",\"", filter) + "\"]}";
    }

    public int newOrder(MutableDirectBuffer buffer, int offset,
                        long cid, long instrumentId, long amount, long price, int flags) {
        byte[] symbol = symbolsByInstrumentId.get(instrumentId);
        if (symbol == null) {
            throw new IllegalArgumentException("Unknown instrumentId: " + instrumentId);
        }
        int position = offset;
        position += command(buffer, position, BitfinexCommand.NEW_ORDER);
        position += putBytes(buffer, position, CID);
        position += buffer.putLongAscii(position, cid);
        position += putBytes(buffer, position, TYPE_EXCHANGE_LIMIT);
        position += putBytes(buffer, position, SYMBOL);
        position += putBytes(buffer, position, symbol);
        position += putBytes(buffer, position, AMOUNT);
        position += putScaled(buffer, position, amount);
        position += putBytes(buffer, position, PRICE);
        position += putScaled(buffer, position, price);
        position += putBytes(buffer, position, FLAGS);
        position += buffer.putIntAscii(position, flags);
        position += putBytes(buffer, position, MESSAGE_END);
        return position - offset;
    }

    public int cancelOrder(MutableDirectBuffer buffer, int offset, long orderId) {
        int position = offset;
        position += command(buffer, position, BitfinexCommand.CANCEL_ORDER);
        position += putBytes(buffer, position, ID);
        position += buffer.putLongAscii(position, orderId);
        position += putBytes(buffer, position, MESSAGE_END);
        return position - offset;
    }

    private static int command(MutableDirectBuffer buffer, int offset, BitfinexCommand command) {
        int position = offset;
        position += putBytes(buffer, position, COMMAND_PREFIX);
        position += buffer.putStringWithoutLengthAscii(position, command.code());
        position += putBytes(buffer, position, COMMAND_SUFFIX);
        return position - offset;
    }

    private static int putScaled(MutableDirectBuffer buffer, int offset, long value) {
        int position = offset;
        if (value < 0) {
            buffer.putByte(position++, (byte) '-');
            value = -value;
        }
        position += buffer.putNaturalLongAscii(position, value / SCALE_FACTOR);
        long fraction = value % SCALE_FACTOR;
        if (fraction == 0) {
            return position - offset;
        }
        int digits = SCALE;
        while (fraction % 10 == 0) {
            fraction /= 10;
            digits--;
        }
        buffer.putByte(position++, (byte) '.');
        for (int i = digits - 1; i >= 0; i--) {
            buffer.putByte(position + i, (byte) ('0' + fraction % 10));
            fraction /= 10;
        }
        position += digits;
        return position - offset;
    }

    private static int putBytes(MutableDirectBuffer buffer, int offset, byte[] bytes) {
        buffer.putBytes(offset, bytes);
        return bytes.length;
    }

    private static byte[] ascii(String value) {
        return value.getBytes(StandardCharsets.US_ASCII);
    }
}
