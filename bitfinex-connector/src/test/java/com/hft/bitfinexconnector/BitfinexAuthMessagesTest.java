package com.hft.bitfinexconnector;

import org.agrona.concurrent.UnsafeBuffer;
import org.junit.jupiter.api.Test;

import java.nio.charset.StandardCharsets;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class BitfinexAuthMessagesTest {

    private static final String ORDER = "[1185815098,null,1575287436979,\"tETHUSD\",1575287438515,1575287438515,"
            + "-2.5,-2.5,\"LIMIT\",null,null,null,0,\"ACTIVE\",null,null,230,0,0,0,null,null,null,0,null,null,null,"
            + "\"API>BFX\",null,null,null]";

    private final JsonFields message = new JsonFields(64);
    private final JsonFields items = new JsonFields(64);
    private final JsonFields item = new JsonFields(64);
    private final JsonFields order = new JsonFields(64);
    private UnsafeBuffer buffer;

    @Test
    void shouldSplitAuthSuccess() {
        split(message, "{\"event\":\"auth\",\"status\":\"OK\",\"chanId\":0,\"userId\":1,\"caps\":{\"orders\":{\"read\":1,\"write\":1}}}");

        assertTrue(message.isObject());
        assertEquals(5, message.count());
        assertTrue(message.textEquals(key("event"), bytes("auth")));
        assertTrue(message.textEquals(key("status"), bytes("OK")));
        assertEquals(0, message.readLong(key("chanId")));
        assertEquals(1, message.readLong(key("userId")));

        nested(item, message, key("caps"));
        assertTrue(item.isObject());
        assertEquals(1, item.count());
    }

    @Test
    void shouldSplitAuthFailure() {
        split(message, "{\"event\":\"auth\",\"status\":\"FAILED\",\"chanId\":0,\"msg\":\"apikey: invalid\",\"code\":10100}");

        assertTrue(message.textEquals(key("status"), bytes("FAILED")));
        assertTrue(message.textEquals(key("msg"), bytes("apikey: invalid")));
        assertEquals(10100, message.readLong(key("code")));
    }

    @Test
    void shouldSplitErrorEvent() {
        split(message, "{\"event\":\"error\",\"msg\":\"auth: invalid\",\"code\":10100}");

        assertTrue(message.textEquals(key("event"), bytes("error")));
        assertTrue(message.textEquals(key("msg"), bytes("auth: invalid")));
        assertEquals(10100, message.readLong(key("code")));
    }

    @Test
    void shouldSplitHeartbeat() {
        split(message, "[0,\"hb\"]");

        assertFalse(message.isObject());
        assertEquals(2, message.count());
        assertEquals(0, message.readLong(0));
        assertTrue(message.textEquals(1, bytes("hb")));
    }

    @Test
    void shouldSplitOrderSnapshot() {
        split(message, "[0,\"os\",[" + ORDER + "," + ORDER + "]]");

        assertEquals(3, message.count());
        assertTrue(message.textEquals(1, bytes("os")));

        nested(items, message, 2);
        assertEquals(2, items.count());

        nested(order, items, 1);
        assertOrder("ACTIVE");
    }

    @Test
    void shouldSplitEmptyOrderSnapshot() {
        split(message, "[0,\"os\",[]]");

        nested(items, message, 2);
        assertEquals(0, items.count());
    }

    @Test
    void shouldSplitNewOrder() {
        split(message, "[0,\"on\"," + ORDER + "]");

        assertTrue(message.textEquals(1, bytes("on")));
        nested(order, message, 2);
        assertOrder("ACTIVE");
    }

    @Test
    void shouldSplitUpdatedOrder() {
        split(message, "[0,\"ou\"," + ORDER.replace("\"ACTIVE\"", "\"PARTIALLY FILLED @ 230.0(-1.0)\"") + "]");

        assertTrue(message.textEquals(1, bytes("ou")));
        nested(order, message, 2);
        assertOrder("PARTIALLY FILLED");
    }

    @Test
    void shouldSplitExecutedOrder() {
        split(message, "[0,\"oc\"," + ORDER.replace("\"ACTIVE\"", "\"EXECUTED @ 230.0(-2.5)\"") + "]");

        assertTrue(message.textEquals(1, bytes("oc")));
        nested(order, message, 2);
        assertOrder("EXECUTED");
    }

    @Test
    void shouldSplitCanceledOrder() {
        split(message, "[0,\"oc\"," + ORDER.replace("\"ACTIVE\"", "\"CANCELED was: PARTIALLY FILLED @ 230.0(-1.0)\"") + "]");

        nested(order, message, 2);
        assertOrder("CANCELED");
    }

    @Test
    void shouldSplitTradeExecuted() {
        split(message, "[0,\"te\",[402088407,\"tETHUSD\",1574963975602,34938060782,-0.2,153.57,\"MARKET\",0,-1,null,null,0]]");

        assertTrue(message.textEquals(1, bytes("te")));
        nested(item, message, 2);
        assertEquals(12, item.count());
        assertEquals(402088407L, item.readLong(0));
        assertTrue(item.textEquals(1, bytes("tETHUSD")));
        assertEquals(34938060782L, item.readLong(3));
        assertEquals(-20_000_000L, item.readScaled(4));
        assertEquals(15_357_000_000L, item.readScaled(5));
        assertEquals(-1, item.readLong(8));
        assertTrue(item.isNull(9));
        assertTrue(item.isNull(10));
        assertEquals(0, item.readLong(11));
    }

    @Test
    void shouldSplitTradeUpdate() {
        split(message, "[0,\"tu\",[402088407,\"tETHUSD\",1574963975602,34938060782,-0.2,153.57,\"MARKET\",0,1,-0.061668,\"USD\",1714466193700]]");

        assertTrue(message.textEquals(1, bytes("tu")));
        nested(item, message, 2);
        assertEquals(12, item.count());
        assertEquals(1, item.readLong(8));
        assertEquals(-6_166_800L, item.readScaled(9));
        assertTrue(item.textEquals(10, bytes("USD")));
        assertEquals(1714466193700L, item.readLong(11));
    }

    @Test
    void shouldSplitWalletSnapshot() {
        split(message, "[0,\"ws\",[[\"exchange\",\"BTC\",0.01,0,null,null,null],[\"exchange\",\"USD\",1000,0,1000,null,null],"
                + "[\"margin\",\"BTC\",5,0,5,null,null]]]");

        assertTrue(message.textEquals(1, bytes("ws")));
        nested(items, message, 2);
        assertEquals(3, items.count());

        nested(item, items, 0);
        assertEquals(7, item.count());
        assertTrue(item.textEquals(0, bytes("exchange")));
        assertTrue(item.textEquals(1, bytes("BTC")));
        assertEquals(1_000_000L, item.readScaled(2));
        assertTrue(item.isNull(4));

        nested(item, items, 1);
        assertTrue(item.textEquals(1, bytes("USD")));
        assertEquals(100_000_000_000L, item.readScaled(2));
        assertEquals(100_000_000_000L, item.readScaled(4));

        nested(item, items, 2);
        assertTrue(item.textEquals(0, bytes("margin")));
    }

    @Test
    void shouldSplitWalletUpdate() {
        split(message, "[0,\"wu\",[\"exchange\",\"BTC\",0.02,0,0.02,\"Exchange 0.01 BTC for USD @ 7804.6\",{\"reason\":\"TRADE\",\"order_id\":1}]]");

        assertTrue(message.textEquals(1, bytes("wu")));
        nested(item, message, 2);
        assertEquals(7, item.count());
        assertEquals(2_000_000L, item.readScaled(2));
        assertEquals(2_000_000L, item.readScaled(4));
        assertTrue(item.textEquals(5, bytes("Exchange 0.01 BTC for USD @ 7804.6")));

        nested(order, item, 6);
        assertTrue(order.isObject());
        assertTrue(order.textEquals(order.find(bytes("reason")), bytes("TRADE")));
        assertEquals(1, order.readLong(order.find(bytes("order_id"))));
    }

    @Test
    void shouldSplitWalletUpdateWithExponent() {
        split(message, "[0,\"wu\",[\"exchange\",\"BTC\",1e-8,0,null,null,null]]");
        nested(item, message, 2);
        assertEquals(1L, item.readScaled(2));

        split(message, "[0,\"wu\",[\"exchange\",\"BTC\",1.5E+2,0,null,null,null]]");
        nested(item, message, 2);
        assertEquals(15_000_000_000L, item.readScaled(2));
    }

    @Test
    void shouldSplitSuccessNotification() {
        split(message, "[0,\"n\",[1575287438515,\"on-req\",null,null," + ORDER + ",null,\"SUCCESS\",\"Submitting limit sell order for -2.5 ETH.\"]]");

        assertTrue(message.textEquals(1, bytes("n")));
        nested(item, message, 2);
        assertEquals(8, item.count());
        assertEquals(1575287438515L, item.readLong(0));
        assertTrue(item.textEquals(1, bytes("on-req")));
        assertTrue(item.isNull(2));
        assertTrue(item.isArray(4));
        assertTrue(item.isNull(5));
        assertTrue(item.textEquals(6, bytes("SUCCESS")));
        assertTrue(item.textEquals(7, bytes("Submitting limit sell order for -2.5 ETH.")));

        nested(order, item, 4);
        assertOrder("ACTIVE");
    }

    @Test
    void shouldSplitErrorNotification() {
        split(message, "[0,\"n\",[1575287438515,\"on-req\",null,null," + ORDER.replace("[1185815098,", "[null,")
                + ",null,\"ERROR\",\"Invalid order: minimum size for ETHUSD is 0.04\"]]");

        nested(item, message, 2);
        assertTrue(item.textEquals(6, bytes("ERROR")));
        assertTrue(item.textEquals(7, bytes("Invalid order: minimum size for ETHUSD is 0.04")));

        nested(order, item, 4);
        assertTrue(order.isNull(0));
        assertEquals(1575287436979L, order.readLong(2));
    }

    @Test
    void shouldSplitPositionMessages() {
        split(message, "[0,\"ps\",[]]");
        assertTrue(message.textEquals(1, bytes("ps")));
        nested(items, message, 2);
        assertEquals(0, items.count());

        split(message, "[0,\"pu\",[\"tBTCUSD\",\"ACTIVE\",0.1,100,0,0,null,null,null,null]]");
        assertTrue(message.textEquals(1, bytes("pu")));
        nested(item, message, 2);
        assertEquals(10, item.count());
        assertTrue(item.textEquals(0, bytes("tBTCUSD")));
    }

    private void assertOrder(String statusPrefix) {
        assertEquals(31, order.count());
        assertEquals(1185815098L, order.readLong(0));
        assertTrue(order.isNull(1));
        assertEquals(1575287436979L, order.readLong(2));
        assertTrue(order.textEquals(3, bytes("tETHUSD")));
        assertEquals(-250_000_000L, order.readScaled(6));
        assertEquals(-250_000_000L, order.readScaled(7));
        assertTrue(order.textEquals(8, bytes("LIMIT")));
        assertTrue(order.textStartsWith(13, bytes(statusPrefix)));
        assertEquals(23_000_000_000L, order.readScaled(16));
        assertEquals(0, order.readScaled(17));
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
}
