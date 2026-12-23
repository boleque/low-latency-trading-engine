package com.hft.bitfinexconnector.out;

import java.nio.charset.StandardCharsets;
import java.util.List;

import org.agrona.DirectBuffer;
import org.agrona.concurrent.UnsafeBuffer;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;

class BitfinexParserTest {

    private final BitfinexListener listener = mock(BitfinexListener.class);
    private final BitfinexParser parser =
            new BitfinexParser(List.of(new BitfinexInstrument("tTESTBTC:TESTUSD", "TESTBTC", 1)), listener);

    @Test
    void shouldParseSuccessfulAuth() {
        parse("""
                {"event":"auth","status":"OK","chanId":0,"userId":1234567,"auth_id":"a1b2c3","caps":{"orders":{"read":1,"write":1},"wallets":{"read":1,"write":0}}}""");

        verify(listener).onAuth(eq(true), eq(0), any(DirectBuffer.class), anyInt(), eq(0));
    }

    @Test
    void shouldParseFailedAuth() {
        parse("""
                {"event":"auth","status":"FAILED","chanId":0,"code":10100,"msg":"apikey: invalid"}""");

        ArgumentCaptor<DirectBuffer> buffer = ArgumentCaptor.forClass(DirectBuffer.class);
        ArgumentCaptor<Integer> offset = ArgumentCaptor.forClass(Integer.class);
        ArgumentCaptor<Integer> length = ArgumentCaptor.forClass(Integer.class);
        verify(listener).onAuth(eq(false), eq(10100), buffer.capture(), offset.capture(), length.capture());
        assertEquals("apikey: invalid", buffer.getValue().getStringWithoutLengthAscii(offset.getValue(), length.getValue()));
    }

    @Test
    void shouldIgnoreOtherMessages() {
        parse("""
                {"event":"info","version":2,"platform":{"status":1}}""");
        parse("""
                [0,"hb"]""");
        parse("""
                [0,"os",[]]""");
        parse("""
                [0,"ws",[["exchange","TESTUSD",100000,0,null,null,null]]]""");

        verifyNoInteractions(listener);
    }

    @Test
    void shouldParseSuccessfulNewOrderNotification() {
        parse("""
                [0,"n",[1766500000000,"on-req",null,null,[123456789,null,1766499999000,"tTESTBTC:TESTUSD",null,null,0.001,0.001,"EXCHANGE LIMIT",null,null,null,4096,"ACTIVE",null,null,46945,0,0,0,null,null,null,0,null,null,null,null,"API>BFX",null,null,null],null,"SUCCESS","Submitting exchange limit buy order for 0.001 TESTBTC."]]""");

        ArgumentCaptor<DirectBuffer> buffer = ArgumentCaptor.forClass(DirectBuffer.class);
        ArgumentCaptor<Integer> offset = ArgumentCaptor.forClass(Integer.class);
        ArgumentCaptor<Integer> length = ArgumentCaptor.forClass(Integer.class);
        verify(listener).onNotification(eq(NotificationType.NEW_ORDER), eq(true), eq(123456789L), eq(1766499999000L),
                buffer.capture(), offset.capture(), length.capture());
        assertEquals("Submitting exchange limit buy order for 0.001 TESTBTC.",
                buffer.getValue().getStringWithoutLengthAscii(offset.getValue(), length.getValue()));
    }

    @Test
    void shouldParseFailedNewOrderNotification() {
        parse("""
                [0,"n",[1766500000000,"on-req",null,null,[null,null,1766499999000,"tTESTBTC:TESTUSD",null,null,0.00001,0.00001,"EXCHANGE LIMIT",null,null,null,4096,null,null,null,46945,0,null,null,null,null,null,0,null,null,null,null,"API>BFX",null,null,null],null,"ERROR","Invalid order: minimum size for TESTBTC/TESTUSD is 0.0002"]]""");

        ArgumentCaptor<DirectBuffer> buffer = ArgumentCaptor.forClass(DirectBuffer.class);
        ArgumentCaptor<Integer> offset = ArgumentCaptor.forClass(Integer.class);
        ArgumentCaptor<Integer> length = ArgumentCaptor.forClass(Integer.class);
        verify(listener).onNotification(eq(NotificationType.NEW_ORDER), eq(false), eq(0L), eq(1766499999000L),
                buffer.capture(), offset.capture(), length.capture());
        assertEquals("Invalid order: minimum size for TESTBTC/TESTUSD is 0.0002",
                buffer.getValue().getStringWithoutLengthAscii(offset.getValue(), length.getValue()));
    }

    @Test
    void shouldParseNewOrder() {
        parse("""
                [0,"on",[123456789,null,1766499999000,"tTESTBTC:TESTUSD",1766500000000,1766500000001,0.001,0.001,"EXCHANGE LIMIT",null,null,null,4096,"ACTIVE",null,null,46945.5,0,0,0,null,null,null,0,0,null,null,null,"API>BFX",null,null,{}]]""");

        verify(listener).onOrder(OrderEvent.NEW, 123456789L, 1766499999000L, 1L,
                100_000L, 100_000L, OrderStatus.ACTIVE, 4_694_550_000_000L, 0L);
    }

    @Test
    void shouldParsePartiallyFilledOrderUpdate() {
        parse("""
                [0,"ou",[123456789,null,1766499999000,"tTESTBTC:TESTUSD",1766500000000,1766500000500,0.0004,0.001,"EXCHANGE LIMIT",null,null,null,4096,"PARTIALLY FILLED @ 46945.5(0.0006)",null,null,46945.5,46945.5,0,0,null,null,null,0,0,null,null,null,"API>BFX",null,null,{}]]""");

        verify(listener).onOrder(OrderEvent.UPDATE, 123456789L, 1766499999000L, 1L,
                40_000L, 100_000L, OrderStatus.PARTIALLY_FILLED, 4_694_550_000_000L, 4_694_550_000_000L);
    }

    @Test
    void shouldParseExecutedSellOrderClose() {
        parse("""
                [0,"oc",[123456790,null,1766499999001,"tTESTBTC:TESTUSD",1766500000000,1766500001000,0,-0.001,"EXCHANGE LIMIT",null,null,null,4096,"EXECUTED @ 46950.0(-0.001)",null,null,46950,46950,0,0,null,null,null,0,0,null,null,null,"API>BFX",null,null,{}]]""");

        verify(listener).onOrder(OrderEvent.CLOSED, 123456790L, 1766499999001L, 1L,
                0L, -100_000L, OrderStatus.EXECUTED, 4_695_000_000_000L, 4_695_000_000_000L);
    }

    @Test
    void shouldParsePostOnlyCanceledOrderClose() {
        parse("""
                [0,"oc",[123456789,null,1766499999000,"tTESTBTC:TESTUSD",1766500000000,1766500000001,0.001,0.001,"EXCHANGE LIMIT",null,null,null,4096,"POSTONLY CANCELED",null,null,46960,0,0,0,null,null,null,0,0,null,null,null,"API>BFX",null,null,{}]]""");

        verify(listener).onOrder(OrderEvent.CLOSED, 123456789L, 1766499999000L, 1L,
                100_000L, 100_000L, OrderStatus.CANCELED, 4_696_000_000_000L, 0L);
    }

    @Test
    void shouldIgnoreOrderOfUnknownInstrument() {
        parse("""
                [0,"on",[123456789,null,1766499999000,"tETHUSD",1766500000000,1766500000001,0.1,0.1,"EXCHANGE LIMIT",null,null,null,0,"ACTIVE",null,null,3000,0,0,0,null,null,null,0,0,null,null,null,"API>BFX",null,null,{}]]""");

        verifyNoInteractions(listener);
    }

    private void parse(String json) {
        byte[] bytes = json.getBytes(StandardCharsets.US_ASCII);
        parser.parse(new UnsafeBuffer(bytes), 0, bytes.length);
    }
}
