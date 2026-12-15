package com.hft.marketdataprotocol.codec;

import org.agrona.MutableDirectBuffer;

import com.hft.marketdataprotocol.sbe.MessageHeaderEncoder;
import com.hft.marketdataprotocol.sbe.OrderModifyEncoder;
import com.hft.marketdataprotocol.sbe.OrderModifyDto;
import com.hft.transport.api.MessageEncoder;

public final class SbeOrderModifyMessageEncoder implements MessageEncoder<OrderModifyDto> {

    public static final int ENCODED_LENGTH = MessageHeaderEncoder.ENCODED_LENGTH + OrderModifyEncoder.BLOCK_LENGTH;

    // mvn -pl market-data-protocol -am compile
    private final MessageHeaderEncoder headerEncoder = new MessageHeaderEncoder();
    private final OrderModifyEncoder orderModifyEncoder = new OrderModifyEncoder();

    @Override
    public int encode(OrderModifyDto message, MutableDirectBuffer buffer, int offset) {
        buffer.boundsCheck(offset, ENCODED_LENGTH);
        orderModifyEncoder.wrapAndApplyHeader(buffer, offset, headerEncoder);
        OrderModifyDto.encodeWith(orderModifyEncoder, message);
        return ENCODED_LENGTH;
    }

}

