package com.hft.marketdataprotocol.codec;

import org.agrona.DirectBuffer;

import com.hft.marketdataprotocol.sbe.MessageHeaderDecoder;

final class SbeHeaderReader {

    private final MessageHeaderDecoder header = new MessageHeaderDecoder();

    MessageHeaderDecoder read(
            DirectBuffer buffer, int offset, int length, int schemaId, int templateId, int minimumBlockLength) {
        if (length < MessageHeaderDecoder.ENCODED_LENGTH) {
            throw new IllegalArgumentException("Incomplete SBE message header");
        }
        buffer.boundsCheck(offset, length);
        header.wrap(buffer, offset);

        if (header.schemaId() != schemaId || header.templateId() != templateId) {
            throw new IllegalArgumentException("Unexpected SBE schema or template: "
                    + header.schemaId() + "/" + header.templateId());
        }

        int blockLength = header.blockLength();
        if (blockLength < minimumBlockLength || blockLength > length - MessageHeaderDecoder.ENCODED_LENGTH) {
            throw new IllegalArgumentException("Invalid SBE block length: " + blockLength);
        }
        return header;
    }
}
