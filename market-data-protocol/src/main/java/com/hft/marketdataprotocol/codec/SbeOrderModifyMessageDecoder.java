package com.hft.marketdataprotocol.codec;

import org.agrona.DirectBuffer;

import com.hft.marketdataprotocol.sbe.MessageHeaderDecoder;
import com.hft.marketdataprotocol.sbe.OrderModifyDecoder;
import com.hft.marketdataprotocol.sbe.OrderModifyDto;
import com.hft.transport.api.MessageDecoder;

public final class SbeOrderModifyMessageDecoder implements MessageDecoder<OrderModifyDto> {

    private final SbeHeaderReader headerReader = new SbeHeaderReader();
    private final OrderModifyDecoder decoder = new OrderModifyDecoder();

    @Override
    public OrderModifyDto decode(DirectBuffer buffer, int offset, int length) {
        MessageHeaderDecoder header = headerReader.read(buffer, offset, length,
                OrderModifyDecoder.SCHEMA_ID, OrderModifyDecoder.TEMPLATE_ID, OrderModifyDecoder.BLOCK_LENGTH);
        decoder.wrap(buffer, offset + MessageHeaderDecoder.ENCODED_LENGTH, header.blockLength(), header.version());
        OrderModifyDto message = new OrderModifyDto();
        OrderModifyDto.decodeWith(decoder, message);
        return message;
    }
}
