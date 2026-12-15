package com.hft.marketdataprotocol.codec;

import org.agrona.MutableDirectBuffer;

import com.hft.marketdataprotocol.sbe.MessageHeaderEncoder;
import com.hft.marketdataprotocol.sbe.SnapshotOrderDto;
import com.hft.marketdataprotocol.sbe.SnapshotOrderEncoder;
import com.hft.transport.api.MessageEncoder;

public final class SbeSnapshotOrderMessageEncoder implements MessageEncoder<SnapshotOrderDto> {

    public static final int ENCODED_LENGTH =
            MessageHeaderEncoder.ENCODED_LENGTH + SnapshotOrderEncoder.BLOCK_LENGTH;

    private final MessageHeaderEncoder headerEncoder = new MessageHeaderEncoder();
    private final SnapshotOrderEncoder encoder = new SnapshotOrderEncoder();

    @Override
    public int encode(SnapshotOrderDto message, MutableDirectBuffer buffer, int offset) {
        buffer.boundsCheck(offset, ENCODED_LENGTH);
        encoder.wrapAndApplyHeader(buffer, offset, headerEncoder);
        SnapshotOrderDto.encodeWith(encoder, message);
        return ENCODED_LENGTH;
    }
}
