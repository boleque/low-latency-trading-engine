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

    /**
     * Encodes a NewOrder command and puts it into the Aeron publication for gateway-out.
     *
     * @param clientOrderId id of the order, chosen by the caller; must be unique, because every report
     *                      from the exchange (accepted, filled, cancelled, rejected) refers back to it,
     *                      and a cancel is sent by it
     * @param instrumentId  internal id of the instrument; gateway-out maps it to the exchange symbol
     * @param side          {@link Side#BUY} or {@link Side#SELL}
     * @param price         limit price, scaled by 10^8
     * @param quantity      order size, always positive, scaled by 10^8
     * @param postOnly      if {@code true}, the order may only rest in the book as a maker and must never
     *                      execute on arrival. If, by the time the order reaches the exchange, the opposite
     *                      side has moved to our price (for example the best ask dropped to our buy price),
     *                      a plain limit order would execute immediately as a taker: it would pay the higher
     *                      taker fee and cross the spread. With this flag the exchange cancels the order
     *                      instead (Bitfinex status {@code POSTONLY CANCELED}), which comes back as
     *                      OrderRejected with reason {@code POST_ONLY}. The passive strategy always sends
     *                      {@code true}
     * @return {@link SendResult#ACCEPTED} if the command was written to the publication; this says nothing
     *         about the exchange, whose answer comes later as a report. Any other value means nothing was sent
     * @throws IllegalArgumentException if {@code side} is neither BUY nor SELL
     */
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
