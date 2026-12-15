package com.hft.marketdataprotocol.codec;

import org.agrona.DirectBuffer;

import com.hft.marketdataprotocol.sbe.MessageHeaderDecoder;
import com.hft.marketdataprotocol.sbe.SnapshotStartDecoder;
import com.hft.marketdataprotocol.sbe.SnapshotStartDto;
import com.hft.transport.api.MessageDecoder;

public final class SbeSnapshotStartMessageDecoder implements MessageDecoder<SnapshotStartDto> {

    private final SbeHeaderReader headerReader = new SbeHeaderReader();
    private final SnapshotStartDecoder decoder = new SnapshotStartDecoder();

    @Override
    public SnapshotStartDto decode(DirectBuffer buffer, int offset, int length) {
        MessageHeaderDecoder header = headerReader.read(buffer, offset, length,
                SnapshotStartDecoder.SCHEMA_ID, SnapshotStartDecoder.TEMPLATE_ID, SnapshotStartDecoder.BLOCK_LENGTH);
        decoder.wrap(buffer, offset + MessageHeaderDecoder.ENCODED_LENGTH, header.blockLength(), header.version());
        SnapshotStartDto message = new SnapshotStartDto();
        SnapshotStartDto.decodeWith(decoder, message);
        return message;
    }
}
