package com.hft.marketdataprotocol;

import java.util.ArrayList;
import java.util.List;

import org.agrona.concurrent.UnsafeBuffer;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import com.hft.marketdataprotocol.codec.SbeOrderAddMessageEncoder;
import com.hft.marketdataprotocol.codec.SbeOrderDeleteMessageEncoder;
import com.hft.marketdataprotocol.codec.SbeOrderModifyMessageEncoder;
import com.hft.marketdataprotocol.codec.SbeSnapshotEndMessageEncoder;
import com.hft.marketdataprotocol.codec.SbeSnapshotOrderMessageEncoder;
import com.hft.marketdataprotocol.codec.SbeSnapshotStartMessageEncoder;
import com.hft.marketdataprotocol.sbe.MessageHeaderDecoder;
import com.hft.marketdataprotocol.sbe.MessageHeaderEncoder;
import com.hft.marketdataprotocol.sbe.OrderAddDecoder;
import com.hft.marketdataprotocol.sbe.OrderAddDto;
import com.hft.marketdataprotocol.sbe.OrderAddEncoder;
import com.hft.marketdataprotocol.sbe.OrderDeleteDto;
import com.hft.marketdataprotocol.sbe.OrderModifyDto;
import com.hft.marketdataprotocol.sbe.Side;
import com.hft.marketdataprotocol.sbe.SnapshotEndDto;
import com.hft.marketdataprotocol.sbe.SnapshotOrderDecoder;
import com.hft.marketdataprotocol.sbe.SnapshotOrderDto;
import com.hft.marketdataprotocol.sbe.SnapshotOrderEncoder;
import com.hft.marketdataprotocol.sbe.SnapshotStartDto;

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
    private final RecordingListener listener = new RecordingListener();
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
        OrderModifyDto dto = new OrderModifyDto();
        dto.instrumentId(INSTRUMENT_ID);
        dto.sequenceNumber(SEQUENCE_NUMBER);
        dto.orderId(ORDER_ID);
        dto.quantity(QUANTITY);
        int length = new SbeOrderModifyMessageEncoder().encode(dto, buffer, 0);

        adapter.onMessage(buffer, 0, length);

        assertEquals(List.of(List.of("onOrderModify", INSTRUMENT_ID, SEQUENCE_NUMBER, ORDER_ID, QUANTITY)),
                listener.calls);
    }

    @Test
    void shouldDispatchOrderDelete() {
        OrderDeleteDto dto = new OrderDeleteDto();
        dto.instrumentId(INSTRUMENT_ID);
        dto.sequenceNumber(SEQUENCE_NUMBER);
        dto.orderId(ORDER_ID);
        int length = new SbeOrderDeleteMessageEncoder().encode(dto, buffer, 0);

        adapter.onMessage(buffer, 0, length);

        assertEquals(List.of(List.of("onOrderDelete", INSTRUMENT_ID, SEQUENCE_NUMBER, ORDER_ID)),
                listener.calls);
    }

    @Test
    void shouldDispatchSnapshotStart() {
        SnapshotStartDto dto = new SnapshotStartDto();
        dto.instrumentId(INSTRUMENT_ID);
        dto.sequenceNumber(SEQUENCE_NUMBER);
        dto.expectedOrderCount(EXPECTED_ORDER_COUNT);
        int length = new SbeSnapshotStartMessageEncoder().encode(dto, buffer, 0);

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
        SnapshotEndDto dto = new SnapshotEndDto();
        dto.instrumentId(INSTRUMENT_ID);
        dto.sequenceNumber(SEQUENCE_NUMBER);
        int length = new SbeSnapshotEndMessageEncoder().encode(dto, buffer, 0);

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
        OrderAddDto dto = new OrderAddDto();
        dto.instrumentId(INSTRUMENT_ID);
        dto.sequenceNumber(SEQUENCE_NUMBER);
        dto.orderId(ORDER_ID);
        dto.side(side);
        dto.price(PRICE);
        dto.quantity(QUANTITY);
        return new SbeOrderAddMessageEncoder().encode(dto, buffer, offset);
    }

    private int encodeSnapshotOrder(int offset, Side side) {
        SnapshotOrderDto dto = new SnapshotOrderDto();
        dto.instrumentId(INSTRUMENT_ID);
        dto.orderId(ORDER_ID);
        dto.side(side);
        dto.price(PRICE);
        dto.quantity(QUANTITY);
        return new SbeSnapshotOrderMessageEncoder().encode(dto, buffer, offset);
    }

    private static final class RecordingListener implements MarketDataListener {

        private final List<List<Object>> calls = new ArrayList<>();

        @Override
        public void onOrderAdd(
                long instrumentId, long sequenceNumber, long orderId, Side side, long price, long quantity) {
            calls.add(List.of("onOrderAdd", instrumentId, sequenceNumber, orderId, side, price, quantity));
        }

        @Override
        public void onOrderModify(long instrumentId, long sequenceNumber, long orderId, long quantity) {
            calls.add(List.of("onOrderModify", instrumentId, sequenceNumber, orderId, quantity));
        }

        @Override
        public void onOrderDelete(long instrumentId, long sequenceNumber, long orderId) {
            calls.add(List.of("onOrderDelete", instrumentId, sequenceNumber, orderId));
        }

        @Override
        public void onSnapshotStart(long instrumentId, long sequenceNumber, long expectedOrderCount) {
            calls.add(List.of("onSnapshotStart", instrumentId, sequenceNumber, expectedOrderCount));
        }

        @Override
        public void onSnapshotOrder(long instrumentId, long orderId, Side side, long price, long quantity) {
            calls.add(List.of("onSnapshotOrder", instrumentId, orderId, side, price, quantity));
        }

        @Override
        public void onSnapshotEnd(long instrumentId, long sequenceNumber) {
            calls.add(List.of("onSnapshotEnd", instrumentId, sequenceNumber));
        }

        @Override
        public void onUnknown(int schemaId, int templateId) {
            calls.add(List.of("onUnknown", schemaId, templateId));
        }

        @Override
        public void onMalformed(int templateId, int length) {
            calls.add(List.of("onMalformed", templateId, length));
        }
    }
}
