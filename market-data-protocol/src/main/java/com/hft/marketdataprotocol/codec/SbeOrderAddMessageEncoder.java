package com.hft.marketdataprotocol.codec;

import org.agrona.MutableDirectBuffer;

import com.hft.marketdataprotocol.sbe.MessageHeaderEncoder;
import com.hft.marketdataprotocol.sbe.OrderAddDto;
import com.hft.marketdataprotocol.sbe.OrderAddEncoder;
import com.hft.transport.api.MessageEncoder;


public final class SbeOrderAddMessageEncoder implements MessageEncoder<OrderAddDto> {

    public static final int ENCODED_LENGTH = MessageHeaderEncoder.ENCODED_LENGTH + OrderAddEncoder.BLOCK_LENGTH;

    // mvn -pl market-data-protocol -am compile
    private final MessageHeaderEncoder headerEncoder = new MessageHeaderEncoder();
    private final OrderAddEncoder orderAddEncoder = new OrderAddEncoder();

    @Override
    public int encode(OrderAddDto message, MutableDirectBuffer buffer, int offset) {
        buffer.boundsCheck(offset, ENCODED_LENGTH);
        orderAddEncoder.wrapAndApplyHeader(buffer, offset, headerEncoder);
        OrderAddDto.encodeWith(orderAddEncoder, message);
        return ENCODED_LENGTH;
    }
}
