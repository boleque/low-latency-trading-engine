package com.hft.marketdataprotocol.codec;

import org.agrona.DirectBuffer;

import com.hft.marketdataprotocol.sbe.MessageHeaderDecoder;
import com.hft.marketdataprotocol.sbe.SnapshotOrderDecoder;
import com.hft.marketdataprotocol.sbe.SnapshotOrderDto;
import com.hft.transport.api.MessageDecoder;

public final class SbeSnapshotOrderMessageDecoder implements MessageDecoder<SnapshotOrderDto> {

    private final SbeHeaderReader headerReader = new SbeHeaderReader();
    private final SnapshotOrderDecoder decoder = new SnapshotOrderDecoder();

    @Override
    public SnapshotOrderDto decode(DirectBuffer buffer, int offset, int length) {
        MessageHeaderDecoder header = headerReader.read(buffer, offset, length,
                SnapshotOrderDecoder.SCHEMA_ID, SnapshotOrderDecoder.TEMPLATE_ID, SnapshotOrderDecoder.BLOCK_LENGTH);
        decoder.wrap(buffer, offset + MessageHeaderDecoder.ENCODED_LENGTH, header.blockLength(), header.version());
        SnapshotOrderDto message = new SnapshotOrderDto();
        SnapshotOrderDto.decodeWith(decoder, message);
        return message;
    }
}
