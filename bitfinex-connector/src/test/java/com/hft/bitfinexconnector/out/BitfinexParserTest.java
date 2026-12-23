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
            new BitfinexParser(List.of(new BitfinexInstrument("tBTCUSD", "BTC", 1)), listener);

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

        verifyNoInteractions(listener);
    }

    private void parse(String json) {
        byte[] bytes = json.getBytes(StandardCharsets.US_ASCII);
        parser.parse(new UnsafeBuffer(bytes), 0, bytes.length);
    }
}
