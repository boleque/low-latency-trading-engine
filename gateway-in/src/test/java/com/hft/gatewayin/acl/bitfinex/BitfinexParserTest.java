package com.hft.gatewayin.acl.bitfinex;

import java.io.IOException;
import java.io.InputStream;
import java.math.BigDecimal;
import java.nio.charset.StandardCharsets;
import java.util.List;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

public class BitfinexParserTest {

    private static final long CHAN_ID = 259447L;

    private final BitfinexParser parser = new BitfinexParser();

    @Test
    void shouldParseInfoEventAsOtherEvent() {
        String json = """
                {"event":"info","version":2,"serverId":"5cf15220-12a5-40a4-9980-f71aaf603add","platform":{"status":1}}""";

        assertEquals(new OtherEvent("info"), parser.parse(json));
    }

    @Test
    void shouldParseConfEvent() {
        String json = """
                {"event":"conf","status":"OK","flags":65536}""";

        assertEquals(new ConfEvent("OK", 65536L), parser.parse(json));
    }

    @Test
    void shouldParseSubscribedEvent() {
        String json = """
                {"event":"subscribed","channel":"book","chanId":259447,"symbol":"tBTCUSD","prec":"R0","freq":"F0","len":"25","pair":"BTCUSD"}""";

        assertEquals(new SubscribedEvent(CHAN_ID, "tBTCUSD"), parser.parse(json));
    }

    @Test
    void shouldParseErrorEvent() {
        String json = """
                {"channel":"book","symbol":"tNOSUCH","prec":"R0","len":"25","event":"error","msg":"symbol: invalid","code":10300,"pair":"NOSUCH"}""";

        assertEquals(new ErrorEvent("symbol: invalid", 10300), parser.parse(json));
    }

    @Test
    void shouldParseSnapshot() throws IOException {
        BookSnapshot snapshot = (BookSnapshot) parser.parse(resource("bitfinex/book-snapshot.json"));

        assertEquals(CHAN_ID, snapshot.chanId());
        assertEquals(2L, snapshot.sequence());
        assertEquals(50, snapshot.orders().size());
        assertEquals(order(251673445677L, "46293", "0.03312"), snapshot.orders().getFirst());
        assertEquals(order(251673434936L, "46347", "-0.37385721"), snapshot.orders().getLast());
    }

    @Test
    void shouldParseBidUpdate() {
        String json = """
                [259447,[251673450487,46294,0.10335105],15]""";

        assertEquals(new BookUpdate(CHAN_ID, order(251673450487L, "46294", "0.10335105"), 15L), parser.parse(json));
    }

    @Test
    void shouldParseAskUpdate() {
        String json = """
                [259447,[251673436834,46349,-0.43677026],20]""";

        assertEquals(new BookUpdate(CHAN_ID, order(251673436834L, "46349", "-0.43677026"), 20L), parser.parse(json));
    }

    @Test
    void shouldParseDeleteAsUpdateWithZeroPrice() {
        String json = """
                [259447,[251673450413,0,-1],13]""";

        assertEquals(new BookUpdate(CHAN_ID, order(251673450413L, "0", "-1"), 13L), parser.parse(json));
    }

    @Test
    void shouldKeepDecimalPriceExact() {
        String json = """
                [259448,[251669384833,3712.2,-3.2268083],4]""";

        assertEquals(new BookUpdate(259448L, order(251669384833L, "3712.2", "-3.2268083"), 4L), parser.parse(json));
    }

    @Test
    void shouldParseHeartbeat() {
        String json = """
                [259447,"hb",886]""";

        assertEquals(new Heartbeat(CHAN_ID, 886L), parser.parse(json));
    }

    @Test
    void shouldRejectChecksumMessage() {
        String json = """
                [259447,"cs",-1324972829,17]""";

        assertThrows(BitfinexParseException.class, () -> parser.parse(json));
    }

    @Test
    void shouldParseEmptySnapshot() {
        String json = """
                [259447,[],2]""";

        assertEquals(new BookSnapshot(CHAN_ID, List.of(), 2L), parser.parse(json));
    }

    @Test
    void shouldRejectHeartbeatWithoutSequence() {
        String json = """
                [259447,"hb"]""";

        assertThrows(BitfinexParseException.class, () -> parser.parse(json));
    }

    @Test
    void shouldRejectUpdateWithoutSequence() {
        String json = """
                [259447,[251673450487,46294,0.10335105]]""";

        assertThrows(BitfinexParseException.class, () -> parser.parse(json));
    }

    @Test
    void shouldRejectNullPrice() {
        String json = """
                [259447,[251673450487,null,0.10335105],15]""";

        assertThrows(BitfinexParseException.class, () -> parser.parse(json));
    }

    @Test
    void shouldRejectTextPrice() {
        String json = """
                [259447,[251673450487,"46294",0.10335105],15]""";

        assertThrows(BitfinexParseException.class, () -> parser.parse(json));
    }

    @Test
    void shouldRejectOrderWithTwoElements() {
        String json = """
                [259447,[251673450487,46294],15]""";

        assertThrows(BitfinexParseException.class, () -> parser.parse(json));
    }

    @Test
    void shouldRejectAggregatedBookEntry() {
        String json = """
                [259447,[42000.5,3,1.5],15]""";

        assertThrows(BitfinexParseException.class, () -> parser.parse(json));
    }

    @Test
    void shouldRejectSubscribedWithoutChanId() {
        String json = """
                {"event":"subscribed","channel":"book","symbol":"tBTCUSD","prec":"R0","freq":"F0","len":"25","pair":"BTCUSD"}""";

        assertThrows(BitfinexParseException.class, () -> parser.parse(json));
    }

    @Test
    void shouldRejectSubscribedToAggregatedBook() {
        String json = """
                {"event":"subscribed","channel":"book","chanId":259447,"symbol":"tBTCUSD","prec":"P0","freq":"F0","len":"25","pair":"BTCUSD"}""";

        assertThrows(BitfinexParseException.class, () -> parser.parse(json));
    }

    @ParameterizedTest
    @ValueSource(strings = {"", "[]", "[1]", "42", "not json"})
    void shouldRejectMalformedInput(String json) {
        assertThrows(BitfinexParseException.class, () -> parser.parse(json));
    }

    private static BitfinexOrder order(long orderId, String price, String amount) {
        return new BitfinexOrder(orderId, new BigDecimal(price), new BigDecimal(amount));
    }

    private static String resource(String name) throws IOException {
        try (InputStream stream = BitfinexParserTest.class.getClassLoader().getResourceAsStream(name)) {
            return new String(stream.readAllBytes(), StandardCharsets.UTF_8);
        }
    }
}
