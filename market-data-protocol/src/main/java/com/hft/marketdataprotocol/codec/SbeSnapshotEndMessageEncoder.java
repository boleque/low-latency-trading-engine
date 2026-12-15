package com.hft.marketdataprotocol.codec;

import org.agrona.MutableDirectBuffer;

import com.hft.marketdataprotocol.sbe.MessageHeaderEncoder;
import com.hft.marketdataprotocol.sbe.SnapshotEndDto;
import com.hft.marketdataprotocol.sbe.SnapshotEndEncoder;
import com.hft.transport.api.MessageEncoder;

public final class SbeSnapshotEndMessageEncoder implements MessageEncoder<SnapshotEndDto> {

    public static final int ENCODED_LENGTH =
            MessageHeaderEncoder.ENCODED_LENGTH + SnapshotEndEncoder.BLOCK_LENGTH;

    private final MessageHeaderEncoder headerEncoder = new MessageHeaderEncoder();
    private final SnapshotEndEncoder encoder = new SnapshotEndEncoder();

    @Override
    public int encode(SnapshotEndDto message, MutableDirectBuffer buffer, int offset) {
        buffer.boundsCheck(offset, ENCODED_LENGTH);
        encoder.wrapAndApplyHeader(buffer, offset, headerEncoder);
        SnapshotEndDto.encodeWith(encoder, message);
        return ENCODED_LENGTH;
    }
}
