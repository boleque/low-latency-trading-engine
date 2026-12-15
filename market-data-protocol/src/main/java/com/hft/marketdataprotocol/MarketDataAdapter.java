package com.hft.marketdataprotocol;

import java.util.Objects;

import org.agrona.DirectBuffer;

import com.hft.marketdataprotocol.sbe.MessageHeaderDecoder;
import com.hft.marketdataprotocol.sbe.OrderAddDecoder;
import com.hft.marketdataprotocol.sbe.OrderDeleteDecoder;
import com.hft.marketdataprotocol.sbe.OrderModifyDecoder;
import com.hft.marketdataprotocol.sbe.Side;
import com.hft.marketdataprotocol.sbe.SnapshotEndDecoder;
import com.hft.marketdataprotocol.sbe.SnapshotOrderDecoder;
import com.hft.marketdataprotocol.sbe.SnapshotStartDecoder;
import com.hft.transport.api.MessageHandler;

public final class MarketDataAdapter implements MessageHandler {

    private final MessageHeaderDecoder header = new MessageHeaderDecoder();
    private final OrderAddDecoder orderAdd = new OrderAddDecoder();
    private final OrderModifyDecoder orderModify = new OrderModifyDecoder();
    private final OrderDeleteDecoder orderDelete = new OrderDeleteDecoder();
    private final SnapshotStartDecoder snapshotStart = new SnapshotStartDecoder();
    private final SnapshotOrderDecoder snapshotOrder = new SnapshotOrderDecoder();
    private final SnapshotEndDecoder snapshotEnd = new SnapshotEndDecoder();
    private final MarketDataListener listener;

    public MarketDataAdapter(MarketDataListener listener) {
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
            case OrderAddDecoder.TEMPLATE_ID -> {
                if (isValidBlock(blockLength, OrderAddDecoder.BLOCK_LENGTH, bodyLength)) {
                    orderAdd.wrap(buffer, bodyOffset, blockLength, version);
                    onOrderAdd(templateId, length);
                } else {
                    listener.onMalformed(templateId, length);
                }
            }
            case OrderModifyDecoder.TEMPLATE_ID -> {
                if (isValidBlock(blockLength, OrderModifyDecoder.BLOCK_LENGTH, bodyLength)) {
                    orderModify.wrap(buffer, bodyOffset, blockLength, version);
                    listener.onOrderModify(
                            orderModify.instrumentId(),
                            orderModify.sequenceNumber(),
                            orderModify.orderId(),
                            orderModify.quantity());
                } else {
                    listener.onMalformed(templateId, length);
                }
            }
            case OrderDeleteDecoder.TEMPLATE_ID -> {
                if (isValidBlock(blockLength, OrderDeleteDecoder.BLOCK_LENGTH, bodyLength)) {
                    orderDelete.wrap(buffer, bodyOffset, blockLength, version);
                    listener.onOrderDelete(
                            orderDelete.instrumentId(),
                            orderDelete.sequenceNumber(),
                            orderDelete.orderId());
                } else {
                    listener.onMalformed(templateId, length);
                }
            }
            case SnapshotStartDecoder.TEMPLATE_ID -> {
                if (isValidBlock(blockLength, SnapshotStartDecoder.BLOCK_LENGTH, bodyLength)) {
                    snapshotStart.wrap(buffer, bodyOffset, blockLength, version);
                    listener.onSnapshotStart(
                            snapshotStart.instrumentId(),
                            snapshotStart.sequenceNumber(),
                            snapshotStart.expectedOrderCount());
                } else {
                    listener.onMalformed(templateId, length);
                }
            }
            case SnapshotOrderDecoder.TEMPLATE_ID -> {
                if (isValidBlock(blockLength, SnapshotOrderDecoder.BLOCK_LENGTH, bodyLength)) {
                    snapshotOrder.wrap(buffer, bodyOffset, blockLength, version);
                    onSnapshotOrder(templateId, length);
                } else {
                    listener.onMalformed(templateId, length);
                }
            }
            case SnapshotEndDecoder.TEMPLATE_ID -> {
                if (isValidBlock(blockLength, SnapshotEndDecoder.BLOCK_LENGTH, bodyLength)) {
                    snapshotEnd.wrap(buffer, bodyOffset, blockLength, version);
                    listener.onSnapshotEnd(
                            snapshotEnd.instrumentId(),
                            snapshotEnd.sequenceNumber());
                } else {
                    listener.onMalformed(templateId, length);
                }
            }
            default -> listener.onUnknown(schemaId, templateId);
        }
    }

    private void onOrderAdd(int templateId, int length) {
        Side side = toSide(orderAdd.sideRaw());
        if (side == null) {
            listener.onMalformed(templateId, length);
            return;
        }
        listener.onOrderAdd(
                orderAdd.instrumentId(),
                orderAdd.sequenceNumber(),
                orderAdd.orderId(),
                side,
                orderAdd.price(),
                orderAdd.quantity());
    }

    private void onSnapshotOrder(int templateId, int length) {
        Side side = toSide(snapshotOrder.sideRaw());
        if (side == null) {
            listener.onMalformed(templateId, length);
            return;
        }
        listener.onSnapshotOrder(
                snapshotOrder.instrumentId(),
                snapshotOrder.orderId(),
                side,
                snapshotOrder.price(),
                snapshotOrder.quantity());
    }

    private static boolean isValidBlock(int blockLength, int minimumBlockLength, int bodyLength) {
        return blockLength >= minimumBlockLength && blockLength <= bodyLength;
    }

    private static Side toSide(short value) {
        if (value == Side.BID.value()) {
            return Side.BID;
        }
        if (value == Side.ASK.value()) {
            return Side.ASK;
        }
        return null;
    }
}
