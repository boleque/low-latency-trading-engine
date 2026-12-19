package com.hft.gatewayout.acl.bitfinex;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.inOrder;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;

import java.lang.management.ManagementFactory;
import java.nio.charset.StandardCharsets;
import java.util.List;

import org.agrona.DirectBuffer;
import org.agrona.concurrent.UnsafeBuffer;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.mockito.InOrder;

class BitfinexParserTest {

    private static final long BTC_USD = 1;
    private static final long ETH_USD = 2;
    private static final List<BitfinexInstrument> INSTRUMENTS = List.of(
            new BitfinexInstrument("tBTCUSD", "BTC", BTC_USD),
            new BitfinexInstrument("tETHUSD", "ETH", ETH_USD));

    private static final String ORDER = "[1185815098,null,1575287436979,\"tETHUSD\",1575287438515,1575287438515,"
            + "-2.5,-2.5,\"LIMIT\",null,null,null,0,\"ACTIVE\",null,null,230,0,0,0,null,null,null,0,null,null,null,"
            + "\"API>BFX\",null,null,null]";

    private BitfinexListener listener;
    private BitfinexParser parser;

    @BeforeEach
    void setUp() {
        listener = mock(BitfinexListener.class);
        parser = new BitfinexParser(INSTRUMENTS, listener);
    }

    @Test
    void shouldParseSuccessfulAuth() {
        parse("{\"event\":\"auth\",\"status\":\"OK\",\"chanId\":0,\"userId\":1,\"caps\":{\"orders\":{\"read\":1,\"write\":1}}}");

        verify(listener).onAuth(eq(true), eq(0), any(), anyInt(), eq(0));
    }

    @Test
    void shouldParseFailedAuthWithMessage() {
        parse("{\"event\":\"auth\",\"status\":\"FAILED\",\"chanId\":0,\"msg\":\"apikey: invalid\",\"code\":10100}");

        ArgumentCaptor<Integer> offset = ArgumentCaptor.forClass(Integer.class);
        ArgumentCaptor<Integer> length = ArgumentCaptor.forClass(Integer.class);
        ArgumentCaptor<DirectBuffer> buffer = ArgumentCaptor.forClass(DirectBuffer.class);
        verify(listener).onAuth(eq(false), eq(10100), buffer.capture(), offset.capture(), length.capture());
        assertEquals("apikey: invalid", buffer.getValue().getStringWithoutLengthAscii(offset.getValue(), length.getValue()));
    }

    @Test
    void shouldParseErrorEvent() {
        parse("{\"event\":\"error\",\"msg\":\"auth: invalid\",\"code\":10100}");

        verify(listener).onError(eq(10100), any(), anyInt(), eq("auth: invalid".length()));
    }

    @Test
    void shouldIgnoreInfoEvent() {
        parse("{\"event\":\"info\",\"version\":2,\"serverId\":\"abc\",\"platform\":{\"status\":1}}");

        verifyNoInteractions(listener);
    }

    @Test
    void shouldParseHeartbeat() {
        parse("[0,\"hb\"]");

        verify(listener).onHeartbeat();
    }

    @Test
    void shouldParseOrderSnapshot() {
        parse("[0,\"os\",[" + ORDER + "," + ORDER + "]]");

        InOrder order = inOrder(listener);
        order.verify(listener).onOrderSnapshotStart();
        order.verify(listener, org.mockito.Mockito.times(2)).onOrder(OrderEvent.SNAPSHOT, 1185815098L, 1575287436979L,
                ETH_USD, -250_000_000L, -250_000_000L, OrderStatus.ACTIVE, 23_000_000_000L, 0L);
        order.verify(listener).onOrderSnapshotEnd();
    }

    @Test
    void shouldParseEmptyOrderSnapshot() {
        parse("[0,\"os\",[]]");

        InOrder order = inOrder(listener);
        order.verify(listener).onOrderSnapshotStart();
        order.verify(listener).onOrderSnapshotEnd();
    }

    @Test
    void shouldParseOrderEvents() {
        parse("[0,\"on\"," + ORDER + "]");
        parse("[0,\"ou\"," + ORDER.replace("\"ACTIVE\"", "\"PARTIALLY FILLED @ 230.0(-1.0)\"") + "]");
        parse("[0,\"oc\"," + ORDER.replace("\"ACTIVE\"", "\"EXECUTED @ 230.0(-2.5)\"") + "]");
        parse("[0,\"oc\"," + ORDER.replace("\"ACTIVE\"", "\"CANCELED was: PARTIALLY FILLED @ 230.0(-1.0)\"") + "]");

        verify(listener).onOrder(OrderEvent.NEW, 1185815098L, 1575287436979L, ETH_USD,
                -250_000_000L, -250_000_000L, OrderStatus.ACTIVE, 23_000_000_000L, 0L);
        verify(listener).onOrder(OrderEvent.UPDATE, 1185815098L, 1575287436979L, ETH_USD,
                -250_000_000L, -250_000_000L, OrderStatus.PARTIALLY_FILLED, 23_000_000_000L, 0L);
        verify(listener).onOrder(OrderEvent.CLOSED, 1185815098L, 1575287436979L, ETH_USD,
                -250_000_000L, -250_000_000L, OrderStatus.EXECUTED, 23_000_000_000L, 0L);
        verify(listener).onOrder(OrderEvent.CLOSED, 1185815098L, 1575287436979L, ETH_USD,
                -250_000_000L, -250_000_000L, OrderStatus.CANCELED, 23_000_000_000L, 0L);
    }

    @Test
    void shouldParseTradeExecutedWithoutFee() {
        parse("[0,\"te\",[402088407,\"tETHUSD\",1574963975602,34938060782,-0.2,153.57,\"MARKET\",0,-1,null,null,0]]");

        verify(listener).onTrade(TradeEvent.EXECUTED, 402088407L, 34938060782L, 0L, ETH_USD,
                -20_000_000L, 15_357_000_000L, false, 0L);
    }

    @Test
    void shouldParseTradeUpdateWithFee() {
        parse("[0,\"tu\",[402088407,\"tETHUSD\",1574963975602,34938060782,-0.2,153.57,\"MARKET\",0,1,-0.061668,\"USD\",1714466193700]]");

        verify(listener).onTrade(TradeEvent.UPDATED, 402088407L, 34938060782L, 1714466193700L, ETH_USD,
                -20_000_000L, 15_357_000_000L, true, -6_166_800L);
    }

    @Test
    void shouldParseWalletSnapshotKeepingOnlyExchangeWalletsOfConfiguredCurrencies() {
        parse("[0,\"ws\",[[\"exchange\",\"BTC\",0.01,0,null,null,null],[\"exchange\",\"USD\",1000,0,1000,null,null],"
                + "[\"margin\",\"BTC\",5,0,5,null,null]]]");

        InOrder order = inOrder(listener);
        order.verify(listener).onWalletSnapshotStart();
        order.verify(listener).onWallet(BTC_USD, 1_000_000L);
        order.verify(listener).onWalletSnapshotEnd();
        org.mockito.Mockito.verifyNoMoreInteractions(listener);
    }

    @Test
    void shouldParseWalletUpdate() {
        parse("[0,\"wu\",[\"exchange\",\"BTC\",0.02,0,0.02,\"Exchange 0.01 BTC for USD @ 7804.6\",{\"reason\":\"TRADE\",\"order_id\":1}]]");

        verify(listener).onWallet(BTC_USD, 2_000_000L);
    }

    @Test
    void shouldParseSuccessfulOrderNotification() {
        parse("[0,\"n\",[1575287438515,\"on-req\",null,null," + ORDER + ",null,\"SUCCESS\",\"Submitting limit sell order for -2.5 ETH.\"]]");

        verify(listener).onNotification(eq(NotificationType.NEW_ORDER), eq(true), eq(1185815098L), eq(1575287436979L),
                any(), anyInt(), eq("Submitting limit sell order for -2.5 ETH.".length()));
    }

    @Test
    void shouldParseRejectedOrderNotificationWithoutOrderId() {
        parse("[0,\"n\",[1575287438515,\"on-req\",null,null," + ORDER.replace("[1185815098,", "[null,")
                + ",null,\"ERROR\",\"Invalid order: minimum size for ETHUSD is 0.04\"]]");

        verify(listener).onNotification(eq(NotificationType.NEW_ORDER), eq(false), eq(0L), eq(1575287436979L),
                any(), anyInt(), anyInt());
    }

    @Test
    void shouldIgnorePositionMessages() {
        parse("[0,\"ps\",[]]");
        parse("[0,\"pu\",[\"tBTCUSD\",\"ACTIVE\",0.1,100,0,0,null,null,null,null]]");

        verifyNoInteractions(listener);
    }

    @Test
    void shouldParseDecimalsWithExponent() {
        parse("[0,\"wu\",[\"exchange\",\"BTC\",1e-8,0,null,null,null]]");
        parse("[0,\"wu\",[\"exchange\",\"BTC\",1.5E+2,0,null,null,null]]");

        verify(listener).onWallet(BTC_USD, 1L);
        verify(listener).onWallet(BTC_USD, 15_000_000_000L);
    }

    @Test
    void shouldRejectMoreThanEightDecimalPlaces() {
        assertThrows(BitfinexParseException.class,
                () -> parse("[0,\"wu\",[\"exchange\",\"BTC\",0.000000001,0,null,null,null]]"));
    }

    @Test
    void shouldRejectMalformedMessages() {
        assertThrows(BitfinexParseException.class, () -> parse("[1,\"hb\"]"));
        assertThrows(BitfinexParseException.class, () -> parse("[0,\"xx\",[]]"));
        assertThrows(BitfinexParseException.class, () -> parse("[0,\"on\",[1,2,3]]"));
        assertThrows(BitfinexParseException.class, () -> parse("[0,\"on\"," + ORDER.replace("tETHUSD", "tXRPUSD") + "]"));
        assertThrows(BitfinexParseException.class, () -> parse("[0,\"hb\""));
        assertThrows(BitfinexParseException.class, () -> parse("[0,\"hb\"]x"));
        assertThrows(BitfinexParseException.class, () -> parse("not json"));
    }

    @Test
    void shouldNotAllocateWhileParsing() {
        BitfinexParser noOpParser = new BitfinexParser(INSTRUMENTS, new NoOpListener());
        UnsafeBuffer[] messages = {
                buffer("[0,\"hb\"]"),
                buffer("[0,\"os\",[" + ORDER + "," + ORDER + "]]"),
                buffer("[0,\"on\"," + ORDER + "]"),
                buffer("[0,\"tu\",[402088407,\"tETHUSD\",1574963975602,34938060782,-0.2,153.57,\"MARKET\",0,1,-0.061668,\"USD\",1714466193700]]"),
                buffer("[0,\"ws\",[[\"exchange\",\"BTC\",0.01,0,null,null,null],[\"exchange\",\"USD\",1000,0,1000,null,null]]]"),
                buffer("[0,\"n\",[1575287438515,\"on-req\",null,null," + ORDER + ",null,\"SUCCESS\",\"Submitting\"]]"),
                buffer("{\"event\":\"auth\",\"status\":\"OK\",\"chanId\":0}")
        };
        com.sun.management.ThreadMXBean threads = (com.sun.management.ThreadMXBean) ManagementFactory.getThreadMXBean();

        for (int i = 0; i < 20_000; i++) {
            for (UnsafeBuffer message : messages) {
                noOpParser.parse(message, 0, message.capacity());
            }
        }
        long before = threads.getCurrentThreadAllocatedBytes();
        for (int i = 0; i < 20_000; i++) {
            for (UnsafeBuffer message : messages) {
                noOpParser.parse(message, 0, message.capacity());
            }
        }
        long allocated = threads.getCurrentThreadAllocatedBytes() - before;

        assertEquals(0, allocated);
    }

    private void parse(String json) {
        UnsafeBuffer buffer = buffer(json);
        parser.parse(buffer, 0, buffer.capacity());
    }

    private static UnsafeBuffer buffer(String json) {
        return new UnsafeBuffer(json.getBytes(StandardCharsets.US_ASCII));
    }

    private static final class NoOpListener implements BitfinexListener {
        @Override public void onAuth(boolean success, int code, DirectBuffer message, int messageOffset, int messageLength) { }
        @Override public void onError(int code, DirectBuffer message, int messageOffset, int messageLength) { }
        @Override public void onHeartbeat() { }
        @Override public void onOrderSnapshotStart() { }
        @Override public void onOrder(OrderEvent event, long orderId, long cid, long instrumentId, long amount,
                                      long amountOrig, OrderStatus status, long price, long priceAvg) { }
        @Override public void onOrderSnapshotEnd() { }
        @Override public void onTrade(TradeEvent event, long tradeId, long orderId, long cid, long instrumentId,
                                      long execAmount, long execPrice, boolean maker, long fee) { }
        @Override public void onWalletSnapshotStart() { }
        @Override public void onWallet(long instrumentId, long balance) { }
        @Override public void onWalletSnapshotEnd() { }
        @Override public void onNotification(NotificationType type, boolean success, long orderId, long cid,
                                             DirectBuffer text, int textOffset, int textLength) { }
    }
}
