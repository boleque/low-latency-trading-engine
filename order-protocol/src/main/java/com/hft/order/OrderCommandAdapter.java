package com.hft.order;

import java.util.Objects;

import org.agrona.DirectBuffer;

import com.hft.order.sbe.BooleanType;
import com.hft.order.sbe.CancelOrderDecoder;
import com.hft.order.sbe.MessageHeaderDecoder;
import com.hft.order.sbe.NewOrderDecoder;
import com.hft.transport.MessageHandler;

public final class OrderCommandAdapter implements MessageHandler {

    private final MessageHeaderDecoder header = new MessageHeaderDecoder();
    private final NewOrderDecoder newOrder = new NewOrderDecoder();
    private final CancelOrderDecoder cancelOrder = new CancelOrderDecoder();
    private final OrderCommandListener listener;

    public OrderCommandAdapter(OrderCommandListener listener) {
        this.listener = Objects.requireNonNull(listener, "listener");
    }

    @Override
    public void onMessage(DirectBuffer buffer, int offset, int length) {
        header.wrap(buffer, offset);
        int bodyOffset = offset + MessageHeaderDecoder.ENCODED_LENGTH;
        int blockLength = header.blockLength();
        int version = header.version();

        switch (header.templateId()) {
            case NewOrderDecoder.TEMPLATE_ID -> {
                newOrder.wrap(buffer, bodyOffset, blockLength, version);
                listener.onNewOrder(
                        newOrder.clientOrderId(),
                        newOrder.instrumentId(),
                        newOrder.side(),
                        newOrder.price(),
                        newOrder.quantity(),
                        newOrder.postOnly() == BooleanType.TRUE);
            }
            case CancelOrderDecoder.TEMPLATE_ID -> {
                cancelOrder.wrap(buffer, bodyOffset, blockLength, version);
                listener.onCancelOrder(cancelOrder.clientOrderId(), cancelOrder.instrumentId());
            }
            default -> {
            }
        }
    }
}
