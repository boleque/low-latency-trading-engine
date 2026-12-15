package com.hft.marketdataprotocol.codec;

import org.agrona.MutableDirectBuffer;

import com.hft.marketdataprotocol.sbe.MessageHeaderEncoder;
import com.hft.marketdataprotocol.sbe.OrderDeleteDto;
import com.hft.marketdataprotocol.sbe.OrderDeleteEncoder;
import com.hft.transport.api.MessageEncoder;


public final class SbeOrderDeleteMessageEncoder implements MessageEncoder<OrderDeleteDto> {

    public static final int ENCODED_LENGTH = MessageHeaderEncoder.ENCODED_LENGTH + OrderDeleteEncoder.BLOCK_LENGTH;

    // mvn -pl market-data-protocol -am compile
    private final MessageHeaderEncoder headerEncoder = new MessageHeaderEncoder();
    private final OrderDeleteEncoder orderDeleteEncoder = new OrderDeleteEncoder();

    @Override
    public int encode(OrderDeleteDto message, MutableDirectBuffer buffer, int offset) {
        buffer.boundsCheck(offset, ENCODED_LENGTH);
        orderDeleteEncoder.wrapAndApplyHeader(buffer, offset, headerEncoder);
        OrderDeleteDto.encodeWith(orderDeleteEncoder, message);
        return ENCODED_LENGTH;
    }
}
