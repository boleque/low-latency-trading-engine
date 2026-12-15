package com.hft.marketdataprotocol.codec;

import org.agrona.DirectBuffer;

import com.hft.marketdataprotocol.sbe.MessageHeaderDecoder;
import com.hft.marketdataprotocol.sbe.OrderDeleteDecoder;
import com.hft.marketdataprotocol.sbe.OrderDeleteDto;
import com.hft.transport.api.MessageDecoder;

public final class SbeOrderDeleteMessageDecoder implements MessageDecoder<OrderDeleteDto> {

    private final SbeHeaderReader headerReader = new SbeHeaderReader();
    private final OrderDeleteDecoder decoder = new OrderDeleteDecoder();

    @Override
    public OrderDeleteDto decode(DirectBuffer buffer, int offset, int length) {
        MessageHeaderDecoder header = headerReader.read(buffer, offset, length,
                OrderDeleteDecoder.SCHEMA_ID, OrderDeleteDecoder.TEMPLATE_ID, OrderDeleteDecoder.BLOCK_LENGTH);
        decoder.wrap(buffer, offset + MessageHeaderDecoder.ENCODED_LENGTH, header.blockLength(), header.version());
        OrderDeleteDto message = new OrderDeleteDto();
        OrderDeleteDto.decodeWith(decoder, message);
        return message;
    }
}
