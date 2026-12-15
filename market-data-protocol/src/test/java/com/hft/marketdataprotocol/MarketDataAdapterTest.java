package com.hft.marketdataprotocol;

import java.util.List;

import org.agrona.concurrent.UnsafeBuffer;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import com.hft.marketdataprotocol.sbe.MessageHeaderDecoder;
import com.hft.marketdataprotocol.sbe.MessageHeaderEncoder;
import com.hft.marketdataprotocol.sbe.OrderAddDecoder;
import com.hft.marketdataprotocol.sbe.OrderAddEncoder;
import com.hft.marketdataprotocol.sbe.OrderDeleteEncoder;
import com.hft.marketdataprotocol.sbe.OrderModifyEncoder;
import com.hft.marketdataprotocol.sbe.Side;
import com.hft.marketdataprotocol.sbe.SnapshotEndEncoder;
import com.hft.marketdataprotocol.sbe.SnapshotOrderDecoder;
import com.hft.marketdataprotocol.sbe.SnapshotOrderEncoder;
import com.hft.marketdataprotocol.sbe.SnapshotStartEncoder;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

public class MarketDataAdapterTest {

    private static final long INSTRUMENT_ID = 7L;
    private static final long SEQUENCE_NUMBER = 100L;
    private static final long ORDER_ID = 42L;
    private static final long PRICE = 1_050L;
    private static final long QUANTITY = 25L;
    private static final long EXPECTED_ORDER_COUNT = 3L;
    private static final int UNKNOWN_TEMPLATE_ID = 99;
    private static final int FOREIGN_SCHEMA_ID = 2;

    private final UnsafeBuffer buffer = new UnsafeBuffer(new byte[256]);
    private final RecordingMarketDataListener listener = new RecordingMarketDataListener();
    private MarketDataAdapter adapter;

    @BeforeEach
    void setUp() {
        adapter = new MarketDataAdapter(listener);
    }

    @Test
    void shouldDispatchOrderAdd() {
        int length = encodeOrderAdd(0, Side.BID);

        adapter.onMessage(buffer, 0, length);

        assertEquals(List.of(List.of("onOrderAdd", INSTRUMENT_ID, SEQUENCE_NUMBER, ORDER_ID, Side.BID, PRICE, QUANTITY)),
                listener.calls);
    }

    @Test
    void shouldDispatchOrderModify() {
        int length = encodeOrderModify();

        adapter.onMessage(buffer, 0, length);

        assertEquals(List.of(List.of("onOrderModify", INSTRUMENT_ID, SEQUENCE_NUMBER, ORDER_ID, QUANTITY)),
                listener.calls);
    }

    @Test
    void shouldDispatchOrderDelete() {
        int length = encodeOrderDelete();

        adapter.onMessage(buffer, 0, length);

        assertEquals(List.of(List.of("onOrderDelete", INSTRUMENT_ID, SEQUENCE_NUMBER, ORDER_ID)),
                listener.calls);
    }

    @Test
    void shouldDispatchSnapshotStart() {
        int length = encodeSnapshotStart();

        adapter.onMessage(buffer, 0, length);

        assertEquals(List.of(List.of("onSnapshotStart", INSTRUMENT_ID, SEQUENCE_NUMBER, EXPECTED_ORDER_COUNT)),
                listener.calls);
    }

    @Test
    void shouldDispatchSnapshotOrder() {
        int length = encodeSnapshotOrder(0, Side.ASK);

        adapter.onMessage(buffer, 0, length);

        assertEquals(List.of(List.of("onSnapshotOrder", INSTRUMENT_ID, ORDER_ID, Side.ASK, PRICE, QUANTITY)),
                listener.calls);
    }

    @Test
    void shouldDispatchSnapshotEnd() {
        int length = encodeSnapshotEnd();

        adapter.onMessage(buffer, 0, length);

        assertEquals(List.of(List.of("onSnapshotEnd", INSTRUMENT_ID, SEQUENCE_NUMBER)), listener.calls);
    }

    @Test
    void shouldDecodeMessageAtNonZeroOffset() {
        int offset = 13;
        int length = encodeOrderAdd(offset, Side.ASK);

        adapter.onMessage(buffer, offset, length);

        assertEquals(List.of(List.of("onOrderAdd", INSTRUMENT_ID, SEQUENCE_NUMBER, ORDER_ID, Side.ASK, PRICE, QUANTITY)),
                listener.calls);
    }

    @Test
    void shouldAcceptLongerBlockFromNewerSchemaVersion() {
        int length = encodeOrderAdd(0, Side.BID);
        int extraBytes = 8;
        new MessageHeaderEncoder().wrap(buffer, 0).blockLength(OrderAddDecoder.BLOCK_LENGTH + extraBytes);

        adapter.onMessage(buffer, 0, length + extraBytes);

        assertEquals(List.of(List.of("onOrderAdd", INSTRUMENT_ID, SEQUENCE_NUMBER, ORDER_ID, Side.BID, PRICE, QUANTITY)),
                listener.calls);
    }

    @Test
    void shouldReportUnknownTemplate() {
        int length = encodeOrderAdd(0, Side.BID);
        new MessageHeaderEncoder().wrap(buffer, 0).templateId(UNKNOWN_TEMPLATE_ID);

        adapter.onMessage(buffer, 0, length);

        assertEquals(List.of(List.of("onUnknown", MessageHeaderDecoder.SCHEMA_ID, UNKNOWN_TEMPLATE_ID)),
                listener.calls);
    }

    @Test
    void shouldReportForeignSchema() {
        int length = encodeOrderAdd(0, Side.BID);
        new MessageHeaderEncoder().wrap(buffer, 0).schemaId(FOREIGN_SCHEMA_ID);

        adapter.onMessage(buffer, 0, length);

        assertEquals(List.of(List.of("onUnknown", FOREIGN_SCHEMA_ID, OrderAddDecoder.TEMPLATE_ID)), listener.calls);
    }

    @Test
    void shouldReportMalformedWhenHeaderIsIncomplete() {
        int length = MessageHeaderDecoder.ENCODED_LENGTH - 1;

        adapter.onMessage(buffer, 0, length);

        assertEquals(List.of(List.of("onMalformed", MessageHeaderDecoder.templateIdNullValue(), length)),
                listener.calls);
    }

    @Test
    void shouldReportMalformedWhenBodyIsTruncated() {
        int length = encodeOrderAdd(0, Side.BID) - 1;

        adapter.onMessage(buffer, 0, length);

        assertEquals(List.of(List.of("onMalformed", OrderAddDecoder.TEMPLATE_ID, length)), listener.calls);
    }

    @Test
    void shouldReportMalformedWhenBlockLengthIsTooSmall() {
        int length = encodeOrderAdd(0, Side.BID);
        new MessageHeaderEncoder().wrap(buffer, 0).blockLength(OrderAddDecoder.BLOCK_LENGTH - 1);

        adapter.onMessage(buffer, 0, length);

        assertEquals(List.of(List.of("onMalformed", OrderAddDecoder.TEMPLATE_ID, length)), listener.calls);
    }

    @Test
    void shouldReportMalformedOrderAddWithUnknownSide() {
        int length = encodeOrderAdd(0, Side.BID);
        buffer.putByte(MessageHeaderEncoder.ENCODED_LENGTH + OrderAddEncoder.sideEncodingOffset(), (byte) 7);

        adapter.onMessage(buffer, 0, length);

        assertEquals(List.of(List.of("onMalformed", OrderAddDecoder.TEMPLATE_ID, length)), listener.calls);
    }

    @Test
    void shouldReportMalformedSnapshotOrderWithUnknownSide() {
        int length = encodeSnapshotOrder(0, Side.ASK);
        buffer.putByte(MessageHeaderEncoder.ENCODED_LENGTH + SnapshotOrderEncoder.sideEncodingOffset(), (byte) 7);

        adapter.onMessage(buffer, 0, length);

        assertEquals(List.of(List.of("onMalformed", SnapshotOrderDecoder.TEMPLATE_ID, length)), listener.calls);
    }

    @Test
    void shouldRejectNullListener() {
        assertThrows(NullPointerException.class, () -> new MarketDataAdapter(null));
    }

    private int encodeOrderAdd(int offset, Side side) {
        new OrderAddEncoder().wrapAndApplyHeader(buffer, offset, new MessageHeaderEncoder())
                .instrumentId(INSTRUMENT_ID)
                .sequenceNumber(SEQUENCE_NUMBER)
                .orderId(ORDER_ID)
                .side(side)
                .price(PRICE)
                .quantity(QUANTITY);
        return MessageHeaderEncoder.ENCODED_LENGTH + OrderAddEncoder.BLOCK_LENGTH;
    }

    private int encodeOrderModify() {
        new OrderModifyEncoder().wrapAndApplyHeader(buffer, 0, new MessageHeaderEncoder())
                .instrumentId(INSTRUMENT_ID)
                .sequenceNumber(SEQUENCE_NUMBER)
                .orderId(ORDER_ID)
                .quantity(QUANTITY);
        return MessageHeaderEncoder.ENCODED_LENGTH + OrderModifyEncoder.BLOCK_LENGTH;
    }

    private int encodeOrderDelete() {
        new OrderDeleteEncoder().wrapAndApplyHeader(buffer, 0, new MessageHeaderEncoder())
                .instrumentId(INSTRUMENT_ID)
                .sequenceNumber(SEQUENCE_NUMBER)
                .orderId(ORDER_ID);
        return MessageHeaderEncoder.ENCODED_LENGTH + OrderDeleteEncoder.BLOCK_LENGTH;
    }

    private int encodeSnapshotStart() {
        new SnapshotStartEncoder().wrapAndApplyHeader(buffer, 0, new MessageHeaderEncoder())
                .instrumentId(INSTRUMENT_ID)
                .sequenceNumber(SEQUENCE_NUMBER)
                .expectedOrderCount(EXPECTED_ORDER_COUNT);
        return MessageHeaderEncoder.ENCODED_LENGTH + SnapshotStartEncoder.BLOCK_LENGTH;
    }

    private int encodeSnapshotOrder(int offset, Side side) {
        new SnapshotOrderEncoder().wrapAndApplyHeader(buffer, offset, new MessageHeaderEncoder())
                .instrumentId(INSTRUMENT_ID)
                .orderId(ORDER_ID)
                .side(side)
                .price(PRICE)
                .quantity(QUANTITY);
        return MessageHeaderEncoder.ENCODED_LENGTH + SnapshotOrderEncoder.BLOCK_LENGTH;
    }

    private int encodeSnapshotEnd() {
        new SnapshotEndEncoder().wrapAndApplyHeader(buffer, 0, new MessageHeaderEncoder())
                .instrumentId(INSTRUMENT_ID)
                .sequenceNumber(SEQUENCE_NUMBER);
        return MessageHeaderEncoder.ENCODED_LENGTH + SnapshotEndEncoder.BLOCK_LENGTH;
    }
}
