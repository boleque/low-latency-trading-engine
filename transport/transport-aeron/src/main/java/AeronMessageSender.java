package com.hft.transport.aeron;

import io.aeron.Publication;
import org.agrona.DirectBuffer;
import com.hft.transport.api.MessageSender;


public class AeronMessageSender implement MessageSender {
    
    private final Publication publication;


    public AeronMessageSender(Publication publication) {
        this.publication = publication;
    }

    @Override
    long send(DirectBuffer buffer, int offset, int length) {
        return publication.offer(buffer, offset, length);
    }

    @Override
    void close() {
        publication.close();
    }

}
