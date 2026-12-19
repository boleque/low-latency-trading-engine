package com.hft.bitfinexjsoncodec;

import org.agrona.concurrent.UnsafeBuffer;
import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class BitfinexPublicMessagesTest {

    private static final long CHAN_ID = 259447L;

    private final JsonFields message = new JsonFields(64);
    private final JsonFields orders = new JsonFields(64);
    private final JsonFields order = new JsonFields(64);
    private UnsafeBuffer buffer;

    @Test
    void shouldSplitInfoEvent() {
        split(message, """
                {"event":"info","version":2,"serverId":"5cf15220-12a5-40a4-9980-f71aaf603add","platform":{"status":1}}""");

        assertTrue(message.isObject());
        assertEquals(4, message.count());
        assertTrue(message.textEquals(key("event"), bytes("info")));
        assertEquals(2, message.readLong(key("version")));
        assertTrue(message.textEquals(key("serverId"), bytes("5cf15220-12a5-40a4-9980-f71aaf603add")));

        nested(order, message, key("platform"));
        assertTrue(order.isObject());
        assertEquals(1, order.readLong(order.find(bytes("status"))));
    }

    @Test
    void shouldSplitInfoEventWithCode() {
        split(message, """
                {"event":"info","code":20051,"msg":"Stopping. Please try to reconnect"}""");

        assertTrue(message.textEquals(key("event"), bytes("info")));
        assertEquals(20051, message.readLong(key("code")));
        assertTrue(message.textEquals(key("msg"), bytes("Stopping. Please try to reconnect")));
    }

    @Test
    void shouldSplitConfEvent() {
        split(message, """
                {"event":"conf","status":"OK","flags":65536}""");

        assertEquals(3, message.count());
        assertTrue(message.textEquals(key("event"), bytes("conf")));
        assertTrue(message.textEquals(key("status"), bytes("OK")));
        assertEquals(65536, message.readLong(key("flags")));
    }

    @Test
    void shouldSplitSubscribedEvent() {
        split(message, """
                {"event":"subscribed","channel":"book","chanId":259447,"symbol":"tBTCUSD","prec":"R0","freq":"F0","len":"25","pair":"BTCUSD"}""");

        assertEquals(8, message.count());
        assertTrue(message.textEquals(key("event"), bytes("subscribed")));
        assertTrue(message.textEquals(key("channel"), bytes("book")));
        assertEquals(CHAN_ID, message.readLong(key("chanId")));
        assertTrue(message.textEquals(key("symbol"), bytes("tBTCUSD")));
        assertTrue(message.textEquals(key("prec"), bytes("R0")));
        assertTrue(message.textEquals(key("len"), bytes("25")));
    }

    @Test
    void shouldSplitErrorEvent() {
        split(message, """
                {"channel":"book","symbol":"tNOSUCH","prec":"R0","len":"25","event":"error","msg":"symbol: invalid","code":10300,"pair":"NOSUCH"}""");

        assertTrue(message.textEquals(key("event"), bytes("error")));
        assertTrue(message.textEquals(key("msg"), bytes("symbol: invalid")));
        assertEquals(10300, message.readLong(key("code")));
    }

    @Test
    void shouldSplitBookSnapshot() throws IOException {
        split(message, resource("bitfinex/book-snapshot.json"));

        assertFalse(message.isObject());
        assertEquals(3, message.count());
        assertEquals(CHAN_ID, message.readLong(0));
        assertTrue(message.isArray(1));
        assertEquals(2, message.readLong(2));

        nested(orders, message, 1);
        assertEquals(50, orders.count());

        nested(order, orders, 0);
        assertEquals(3, order.count());
        assertEquals(251673445677L, order.readLong(0));
        assertEquals(4_629_300_000_000L, order.readScaled(1));
        assertEquals(3_312_000L, order.readScaled(2));

        nested(order, orders, 49);
        assertEquals(251673434936L, order.readLong(0));
        assertEquals(4_634_700_000_000L, order.readScaled(1));
        assertEquals(-37_385_721L, order.readScaled(2));
    }

    @Test
    void shouldSplitEmptyBookSnapshot() {
        split(message, """
                [259447,[],2]""");

        assertEquals(3, message.count());
        nested(orders, message, 1);
        assertEquals(0, orders.count());
        assertEquals(2, message.readLong(2));
    }

    @Test
    void shouldSplitBidUpdate() {
        split(message, """
                [259447,[251673450487,46294,0.10335105],15]""");

        assertEquals(3, message.count());
        assertEquals(CHAN_ID, message.readLong(0));
        assertEquals(15, message.readLong(2));

        nested(order, message, 1);
        assertEquals(251673450487L, order.readLong(0));
        assertEquals(4_629_400_000_000L, order.readScaled(1));
        assertEquals(10_335_105L, order.readScaled(2));
    }

    @Test
    void shouldSplitAskUpdate() {
        split(message, """
                [259447,[251673436834,46349,-0.43677026],20]""");

        nested(order, message, 1);
        assertEquals(251673436834L, order.readLong(0));
        assertEquals(4_634_900_000_000L, order.readScaled(1));
        assertEquals(-43_677_026L, order.readScaled(2));
    }

    @Test
    void shouldSplitFractionalPriceUpdate() {
        split(message, """
                [259448,[251669384833,3712.2,-3.2268083],4]""");

        nested(order, message, 1);
        assertEquals(371_220_000_000L, order.readScaled(1));
        assertEquals(-322_680_830L, order.readScaled(2));
    }

    @Test
    void shouldSplitDeleteUpdate() {
        split(message, """
                [259447,[251673450413,0,-1],13]""");

        nested(order, message, 1);
        assertEquals(251673450413L, order.readLong(0));
        assertEquals(0, order.readScaled(1));
        assertEquals(-100_000_000L, order.readScaled(2));
        assertEquals(13, message.readLong(2));
    }

    @Test
    void shouldSplitHeartbeat() {
        split(message, """
                [259447,"hb",886]""");

        assertEquals(3, message.count());
        assertEquals(CHAN_ID, message.readLong(0));
        assertTrue(message.textEquals(1, bytes("hb")));
        assertEquals(886, message.readLong(2));
    }

    @Test
    void shouldSplitChecksum() {
        split(message, """
                [259447,"cs",-1324972829,17]""");

        assertEquals(4, message.count());
        assertTrue(message.textEquals(1, bytes("cs")));
        assertEquals(-1324972829L, message.readLong(2));
        assertEquals(17, message.readLong(3));
    }

    private int key(String name) {
        return message.find(bytes(name));
    }

    private void split(JsonFields fields, String json) {
        byte[] bytes = json.getBytes(StandardCharsets.UTF_8);
        buffer = new UnsafeBuffer(bytes);
        fields.split(buffer, 0, bytes.length);
    }

    private void nested(JsonFields target, JsonFields source, int index) {
        target.split(buffer, source.start(index), source.length(index));
    }

    private static byte[] bytes(String value) {
        return value.getBytes(StandardCharsets.US_ASCII);
    }

    private static String resource(String name) throws IOException {
        try (InputStream stream = BitfinexPublicMessagesTest.class.getClassLoader().getResourceAsStream(name)) {
            return new String(stream.readAllBytes(), StandardCharsets.UTF_8);
        }
    }
}
