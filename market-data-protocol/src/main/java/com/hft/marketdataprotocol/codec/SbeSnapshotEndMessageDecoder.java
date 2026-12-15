package com.hft.marketdataprotocol.codec;

import org.agrona.DirectBuffer;

import com.hft.marketdataprotocol.sbe.MessageHeaderDecoder;
import com.hft.marketdataprotocol.sbe.SnapshotEndDecoder;
import com.hft.marketdataprotocol.sbe.SnapshotEndDto;
import com.hft.transport.api.MessageDecoder;

public final class SbeSnapshotEndMessageDecoder implements MessageDecoder<SnapshotEndDto> {

    private final SbeHeaderReader headerReader = new SbeHeaderReader();
    private final SnapshotEndDecoder decoder = new SnapshotEndDecoder();

    @Override
    public SnapshotEndDto decode(DirectBuffer buffer, int offset, int length) {
        MessageHeaderDecoder header = headerReader.read(buffer, offset, length,
                SnapshotEndDecoder.SCHEMA_ID, SnapshotEndDecoder.TEMPLATE_ID, SnapshotEndDecoder.BLOCK_LENGTH);
        decoder.wrap(buffer, offset + MessageHeaderDecoder.ENCODED_LENGTH, header.blockLength(), header.version());
        SnapshotEndDto message = new SnapshotEndDto();
        SnapshotEndDto.decodeWith(decoder, message);
        return message;
    }
}
