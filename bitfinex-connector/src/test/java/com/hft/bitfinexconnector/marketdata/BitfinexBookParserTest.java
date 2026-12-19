package com.hft.bitfinexconnector.marketdata;

import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.util.Map;

import org.agrona.DirectBuffer;
import org.agrona.concurrent.UnsafeBuffer;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.mockito.ArgumentCaptor;
import org.mockito.InOrder;

import com.hft.bitfinexconnector.BitfinexParseException;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.inOrder;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.verifyNoMoreInteractions;

class BitfinexBookParserTest {

    private static final long CHAN_ID = 259447L;
    private static final long INSTRUMENT_ID = 1L;

    private final BitfinexBookListener listener = mock(BitfinexBookListener.class);
    private final BitfinexBookParser parser = new BitfinexBookParser(Map.of("tBTCUSD", INSTRUMENT_ID), 25, listener);

    @Test
    void shouldIgnoreInfoEvent() {
        parse("""
                {"event":"info","version":2,"serverId":"5cf15220-12a5-40a4-9980-f71aaf603add","platform":{"status":1}}""");

        verifyNoInteractions(listener);
    }

    @Test
    void shouldParseConfEvent() {
        parse("""
                {"event":"conf","status":"OK","flags":65536}""");

        verify(listener).onConf(true, 65536L);
    }

    @Test
    void shouldParseSubscribedEvent() {
        parse("""
                {"event":"subscribed","channel":"book","chanId":259447,"symbol":"tBTCUSD","prec":"R0","freq":"F0","len":"25","pair":"BTCUSD"}""");

        verify(listener).onSubscribed(CHAN_ID, INSTRUMENT_ID);
    }

    @Test
    void shouldParseErrorEvent() {
        DirectBuffer buffer = parse("""
                {"channel":"book","symbol":"tNOSUCH","prec":"R0","len":"25","event":"error","msg":"symbol: invalid","code":10300,"pair":"NOSUCH"}""");

        ArgumentCaptor<Integer> offset = ArgumentCaptor.forClass(Integer.class);
        ArgumentCaptor<Integer> length = ArgumentCaptor.forClass(Integer.class);
        verify(listener).onError(eq(10300), eq(buffer), offset.capture(), length.capture());
        assertEquals("symbol: invalid", buffer.getStringWithoutLengthAscii(offset.getValue(), length.getValue()));
    }

    @Test
    void shouldParseSnapshot() throws IOException {
        parse(resource("bitfinex/book-snapshot.json"));

        InOrder inOrder = inOrder(listener);
        inOrder.verify(listener).onSnapshotStart(CHAN_ID, 2L, 50);
        inOrder.verify(listener).onSnapshotOrder(251673445677L, 4_629_300_000_000L, 3_312_000L);
        inOrder.verify(listener).onSnapshotOrder(251673434936L, 4_634_700_000_000L, -37_385_721L);
        inOrder.verify(listener).onSnapshotEnd();
        verify(listener, times(50)).onSnapshotOrder(anyLong(), anyLong(), anyLong());
    }

    @Test
    void shouldParseEmptySnapshot() {
        parse("""
                [259447,[],2]""");

        InOrder inOrder = inOrder(listener);
        inOrder.verify(listener).onSnapshotStart(CHAN_ID, 2L, 0);
        inOrder.verify(listener).onSnapshotEnd();
        verifyNoMoreInteractions(listener);
    }

    @Test
    void shouldNotStartSnapshotWithInvalidOrder() {
        assertThrows(BitfinexParseException.class, () -> parse("""
                [259447,[[1,100,1],[2,null,1]],2]"""));

        verifyNoInteractions(listener);
    }

    @Test
    void shouldParseBidUpdate() {
        parse("""
                [259447,[251673450487,46294,0.10335105],15]""");

        verify(listener).onUpdate(CHAN_ID, 15L, 251673450487L, 4_629_400_000_000L, 10_335_105L);
    }

    @Test
    void shouldParseAskUpdate() {
        parse("""
                [259447,[251673436834,46349,-0.43677026],20]""");

        verify(listener).onUpdate(CHAN_ID, 20L, 251673436834L, 4_634_900_000_000L, -43_677_026L);
    }

    @Test
    void shouldParseDeleteAsUpdateWithZeroPrice() {
        parse("""
                [259447,[251673450413,0,-1],13]""");

        verify(listener).onUpdate(CHAN_ID, 13L, 251673450413L, 0L, -100_000_000L);
    }

    @Test
    void shouldKeepDecimalPriceExact() {
        parse("""
                [259448,[251669384833,3712.2,-3.2268083],4]""");

        verify(listener).onUpdate(259448L, 4L, 251669384833L, 371_220_000_000L, -322_680_830L);
    }

    @Test
    void shouldParseHeartbeat() {
        parse("""
                [259447,"hb",886]""");

        verify(listener).onHeartbeat(CHAN_ID, 886L);
    }

    @Test
    void shouldRejectChecksumMessage() {
        assertRejected("""
                [259447,"cs",-1324972829,17]""");
    }

    @Test
    void shouldRejectHeartbeatWithoutSequence() {
        assertRejected("""
                [259447,"hb"]""");
    }

    @Test
    void shouldRejectUpdateWithoutSequence() {
        assertRejected("""
                [259447,[251673450487,46294,0.10335105]]""");
    }

    @Test
    void shouldRejectNullPrice() {
        assertRejected("""
                [259447,[251673450487,null,0.10335105],15]""");
    }

    @Test
    void shouldRejectTextPrice() {
        assertRejected("""
                [259447,[251673450487,"46294",0.10335105],15]""");
    }

    @Test
    void shouldRejectOrderWithTwoElements() {
        assertRejected("""
                [259447,[251673450487,46294],15]""");
    }

    @Test
    void shouldRejectAggregatedBookEntry() {
        assertRejected("""
                [259447,[42000.5,3,1.5],15]""");
    }

    @Test
    void shouldRejectSubscribedWithoutChanId() {
        assertRejected("""
                {"event":"subscribed","channel":"book","symbol":"tBTCUSD","prec":"R0","freq":"F0","len":"25","pair":"BTCUSD"}""");
    }

    @Test
    void shouldRejectSubscribedToAggregatedBook() {
        assertRejected("""
                {"event":"subscribed","channel":"book","chanId":259447,"symbol":"tBTCUSD","prec":"P0","freq":"F0","len":"25","pair":"BTCUSD"}""");
    }

    @Test
    void shouldRejectUnknownSymbol() {
        assertThrows(IllegalStateException.class, () -> parse("""
                {"event":"subscribed","channel":"book","chanId":259447,"symbol":"tETHUSD","prec":"R0","freq":"F0","len":"25","pair":"ETHUSD"}"""));
        verify(listener, times(0)).onSubscribed(anyLong(), anyLong());
    }

    @ParameterizedTest
    @ValueSource(strings = {"", "[]", "[1]", "42", "not json"})
    void shouldRejectMalformedInput(String json) {
        assertRejected(json);
    }

    private void assertRejected(String json) {
        assertThrows(BitfinexParseException.class, () -> parse(json));
        verify(listener, times(0)).onError(anyInt(), any(), anyInt(), anyInt());
    }

    private DirectBuffer parse(String json) {
        byte[] bytes = json.getBytes(StandardCharsets.US_ASCII);
        UnsafeBuffer buffer = new UnsafeBuffer(bytes);
        parser.parse(buffer, 0, bytes.length);
        return buffer;
    }

    private static String resource(String name) throws IOException {
        try (InputStream stream = BitfinexBookParserTest.class.getClassLoader().getResourceAsStream(name)) {
            return new String(stream.readAllBytes(), StandardCharsets.UTF_8);
        }
    }
}
