package com.hft.order;

import java.util.Objects;

import io.aeron.Publication;
import io.aeron.logbuffer.BufferClaim;

import com.hft.order.sbe.BooleanType;
import com.hft.order.sbe.CancelOrderEncoder;
import com.hft.order.sbe.MessageHeaderEncoder;
import com.hft.order.sbe.NewOrderEncoder;
import com.hft.order.sbe.Side;
import com.hft.transport.SendResult;

public final class OrderCommandPublisher {

    private static final int NEW_ORDER_LENGTH =
            MessageHeaderEncoder.ENCODED_LENGTH + NewOrderEncoder.BLOCK_LENGTH;
    private static final int CANCEL_ORDER_LENGTH =
            MessageHeaderEncoder.ENCODED_LENGTH + CancelOrderEncoder.BLOCK_LENGTH;

    private final Publication publication;
    private final BufferClaim claim = new BufferClaim();
    private final MessageHeaderEncoder header = new MessageHeaderEncoder();
    private final NewOrderEncoder newOrder = new NewOrderEncoder();
    private final CancelOrderEncoder cancelOrder = new CancelOrderEncoder();

    public OrderCommandPublisher(Publication publication) {
        this.publication = Objects.requireNonNull(publication, "publication");
    }

    public SendResult publishNewOrder(
            long clientOrderId, long instrumentId, Side side, long price, long quantity, boolean postOnly) {
        requireTradableSide(side);
        long result = publication.tryClaim(NEW_ORDER_LENGTH, claim);
        if (result > 0) {
            newOrder.wrapAndApplyHeader(claim.buffer(), claim.offset(), header)
                    .clientOrderId(clientOrderId)
                    .instrumentId(instrumentId)
                    .side(side)
                    .price(price)
                    .quantity(quantity)
                    .postOnly(postOnly ? BooleanType.TRUE : BooleanType.FALSE);
            claim.commit();
        }
        return toSendResult(result);
    }

    public SendResult publishCancelOrder(long clientOrderId, long instrumentId) {
        long result = publication.tryClaim(CANCEL_ORDER_LENGTH, claim);
        if (result > 0) {
            cancelOrder.wrapAndApplyHeader(claim.buffer(), claim.offset(), header)
                    .clientOrderId(clientOrderId)
                    .instrumentId(instrumentId);
            claim.commit();
        }
        return toSendResult(result);
    }

    private static void requireTradableSide(Side side) {
        if (side != Side.BUY && side != Side.SELL) {
            throw new IllegalArgumentException("Unexpected side: " + side);
        }
    }

    private static SendResult toSendResult(long result) {
        if (result > 0) {
            return SendResult.ACCEPTED;
        }
        if (result == Publication.BACK_PRESSURED || result == Publication.ADMIN_ACTION) {
            return SendResult.RETRY_LATER;
        }
        if (result == Publication.NOT_CONNECTED) {
            return SendResult.NOT_CONNECTED;
        }
        if (result == Publication.CLOSED) {
            return SendResult.CLOSED;
        }
        if (result == Publication.MAX_POSITION_EXCEEDED) {
            return SendResult.MAX_POSITION_EXCEEDED;
        }
        throw new IllegalStateException("Unexpected Aeron publication result: " + result);
    }
}
