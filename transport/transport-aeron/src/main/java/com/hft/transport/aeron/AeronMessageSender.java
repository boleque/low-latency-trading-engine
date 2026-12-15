package com.hft.transport.aeron;

import io.aeron.Publication;
import org.agrona.DirectBuffer;
import com.hft.transport.api.MessageSender;


public class AeronMessageSender implements MessageSender {
    
    private final Publication publication;


    public AeronMessageSender(Publication publication) {
        this.publication = publication;
    }

    @Override
    public long send(DirectBuffer buffer, int offset, int length) {
        return publication.offer(buffer, offset, length);
    }

    @Override
    public void close() {
        publication.close();
    }

}
