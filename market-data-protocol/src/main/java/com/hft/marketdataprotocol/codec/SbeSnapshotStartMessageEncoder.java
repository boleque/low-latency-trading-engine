package com.hft.marketdataprotocol.codec;

import org.agrona.MutableDirectBuffer;

import com.hft.marketdataprotocol.sbe.MessageHeaderEncoder;
import com.hft.marketdataprotocol.sbe.SnapshotStartDto;
import com.hft.marketdataprotocol.sbe.SnapshotStartEncoder;
import com.hft.transport.api.MessageEncoder;

public final class SbeSnapshotStartMessageEncoder implements MessageEncoder<SnapshotStartDto> {

    public static final int ENCODED_LENGTH =
            MessageHeaderEncoder.ENCODED_LENGTH + SnapshotStartEncoder.BLOCK_LENGTH;

    private final MessageHeaderEncoder headerEncoder = new MessageHeaderEncoder();
    private final SnapshotStartEncoder encoder = new SnapshotStartEncoder();

    @Override
    public int encode(SnapshotStartDto message, MutableDirectBuffer buffer, int offset) {
        buffer.boundsCheck(offset, ENCODED_LENGTH);
        encoder.wrapAndApplyHeader(buffer, offset, headerEncoder);
        SnapshotStartDto.encodeWith(encoder, message);
        return ENCODED_LENGTH;
    }
}
