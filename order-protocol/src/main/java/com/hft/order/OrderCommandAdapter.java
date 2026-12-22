package com.hft.order;

import java.util.Objects;

import org.agrona.DirectBuffer;

import com.hft.order.sbe.BooleanType;
import com.hft.order.sbe.CancelOrderDecoder;
import com.hft.order.sbe.MessageHeaderDecoder;
import com.hft.order.sbe.NewOrderDecoder;
import com.hft.order.sbe.Side;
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
        if (length < MessageHeaderDecoder.ENCODED_LENGTH) {
            listener.onMalformed(MessageHeaderDecoder.templateIdNullValue(), length);
            return;
        }

        header.wrap(buffer, offset);
        int schemaId = header.schemaId();
        int templateId = header.templateId();
        if (schemaId != MessageHeaderDecoder.SCHEMA_ID) {
            listener.onUnknown(schemaId, templateId);
            return;
        }

        int blockLength = header.blockLength();
        int version = header.version();
        int bodyOffset = offset + MessageHeaderDecoder.ENCODED_LENGTH;
        int bodyLength = length - MessageHeaderDecoder.ENCODED_LENGTH;

        switch (templateId) {
            case NewOrderDecoder.TEMPLATE_ID -> {
                if (isValidBlock(blockLength, NewOrderDecoder.BLOCK_LENGTH, bodyLength)) {
                    newOrder.wrap(buffer, bodyOffset, blockLength, version);
                    onNewOrder(templateId, length);
                } else {
                    listener.onMalformed(templateId, length);
                }
            }
            case CancelOrderDecoder.TEMPLATE_ID -> {
                if (isValidBlock(blockLength, CancelOrderDecoder.BLOCK_LENGTH, bodyLength)) {
                    cancelOrder.wrap(buffer, bodyOffset, blockLength, version);
                    listener.onCancelOrder(cancelOrder.clientOrderId(), cancelOrder.instrumentId());
                } else {
                    listener.onMalformed(templateId, length);
                }
            }
            default -> listener.onUnknown(schemaId, templateId);
        }
    }

    private void onNewOrder(int templateId, int length) {
        Side side = toSide(newOrder.sideRaw());
        short postOnly = newOrder.postOnlyRaw();
        if (side == null || (postOnly != BooleanType.TRUE.value() && postOnly != BooleanType.FALSE.value())) {
            listener.onMalformed(templateId, length);
            return;
        }
        listener.onNewOrder(
                newOrder.clientOrderId(),
                newOrder.instrumentId(),
                side,
                newOrder.price(),
                newOrder.quantity(),
                postOnly == BooleanType.TRUE.value());
    }

    private static boolean isValidBlock(int blockLength, int minimumBlockLength, int bodyLength) {
        return blockLength >= minimumBlockLength && blockLength <= bodyLength;
    }

    private static Side toSide(short value) {
        if (value == Side.BUY.value()) {
            return Side.BUY;
        }
        if (value == Side.SELL.value()) {
            return Side.SELL;
        }
        return null;
    }
}
