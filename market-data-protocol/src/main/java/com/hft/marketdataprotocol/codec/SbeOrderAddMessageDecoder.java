package com.hft.marketdataprotocol.codec;

import org.agrona.DirectBuffer;

import com.hft.marketdataprotocol.sbe.MessageHeaderDecoder;
import com.hft.marketdataprotocol.sbe.OrderAddDecoder;
import com.hft.marketdataprotocol.sbe.OrderAddDto;
import com.hft.transport.api.MessageDecoder;

public final class SbeOrderAddMessageDecoder implements MessageDecoder<OrderAddDto> {

    private final SbeHeaderReader headerReader = new SbeHeaderReader();
    private final OrderAddDecoder decoder = new OrderAddDecoder();

    @Override
    public OrderAddDto decode(DirectBuffer buffer, int offset, int length) {
        MessageHeaderDecoder header = headerReader.read(buffer, offset, length,
                OrderAddDecoder.SCHEMA_ID, OrderAddDecoder.TEMPLATE_ID, OrderAddDecoder.BLOCK_LENGTH);
        decoder.wrap(buffer, offset + MessageHeaderDecoder.ENCODED_LENGTH, header.blockLength(), header.version());
        OrderAddDto message = new OrderAddDto();
        OrderAddDto.decodeWith(decoder, message);
        return message;
    }
}
