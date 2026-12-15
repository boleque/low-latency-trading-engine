package com.hft.marketdataprotocol;

import java.util.Objects;

import io.aeron.Publication;
import io.aeron.logbuffer.BufferClaim;

import com.hft.marketdataprotocol.sbe.MessageHeaderEncoder;
import com.hft.marketdataprotocol.sbe.OrderAddEncoder;
import com.hft.marketdataprotocol.sbe.OrderDeleteEncoder;
import com.hft.marketdataprotocol.sbe.OrderModifyEncoder;
import com.hft.marketdataprotocol.sbe.Side;
import com.hft.marketdataprotocol.sbe.SnapshotEndEncoder;
import com.hft.marketdataprotocol.sbe.SnapshotOrderEncoder;
import com.hft.marketdataprotocol.sbe.SnapshotStartEncoder;
import com.hft.transport.api.SendResult;

public final class MarketDataPublisher {

    private static final int ORDER_ADD_LENGTH =
            MessageHeaderEncoder.ENCODED_LENGTH + OrderAddEncoder.BLOCK_LENGTH;
    private static final int ORDER_MODIFY_LENGTH =
            MessageHeaderEncoder.ENCODED_LENGTH + OrderModifyEncoder.BLOCK_LENGTH;
    private static final int ORDER_DELETE_LENGTH =
            MessageHeaderEncoder.ENCODED_LENGTH + OrderDeleteEncoder.BLOCK_LENGTH;
    private static final int SNAPSHOT_START_LENGTH =
            MessageHeaderEncoder.ENCODED_LENGTH + SnapshotStartEncoder.BLOCK_LENGTH;
    private static final int SNAPSHOT_ORDER_LENGTH =
            MessageHeaderEncoder.ENCODED_LENGTH + SnapshotOrderEncoder.BLOCK_LENGTH;
    private static final int SNAPSHOT_END_LENGTH =
            MessageHeaderEncoder.ENCODED_LENGTH + SnapshotEndEncoder.BLOCK_LENGTH;

    private final Publication publication;
    private final BufferClaim claim = new BufferClaim();
    private final MessageHeaderEncoder header = new MessageHeaderEncoder();
    private final OrderAddEncoder orderAdd = new OrderAddEncoder();
    private final OrderModifyEncoder orderModify = new OrderModifyEncoder();
    private final OrderDeleteEncoder orderDelete = new OrderDeleteEncoder();
    private final SnapshotStartEncoder snapshotStart = new SnapshotStartEncoder();
    private final SnapshotOrderEncoder snapshotOrder = new SnapshotOrderEncoder();
    private final SnapshotEndEncoder snapshotEnd = new SnapshotEndEncoder();

    public MarketDataPublisher(Publication publication) {
        this.publication = Objects.requireNonNull(publication, "publication");
    }

    public SendResult publishOrderAdd(
            long instrumentId, long sequenceNumber, long orderId, Side side, long price, long quantity) {
        requireTradableSide(side);
        long result = publication.tryClaim(ORDER_ADD_LENGTH, claim);
        if (result > 0) {
            orderAdd.wrapAndApplyHeader(claim.buffer(), claim.offset(), header)
                    .instrumentId(instrumentId)
                    .sequenceNumber(sequenceNumber)
                    .orderId(orderId)
                    .side(side)
                    .price(price)
                    .quantity(quantity);
            claim.commit();
        }
        return toSendResult(result);
    }

    public SendResult publishOrderModify(long instrumentId, long sequenceNumber, long orderId, long quantity) {
        long result = publication.tryClaim(ORDER_MODIFY_LENGTH, claim);
        if (result > 0) {
            orderModify.wrapAndApplyHeader(claim.buffer(), claim.offset(), header)
                    .instrumentId(instrumentId)
                    .sequenceNumber(sequenceNumber)
                    .orderId(orderId)
                    .quantity(quantity);
            claim.commit();
        }
        return toSendResult(result);
    }

    public SendResult publishOrderDelete(long instrumentId, long sequenceNumber, long orderId) {
        long result = publication.tryClaim(ORDER_DELETE_LENGTH, claim);
        if (result > 0) {
            orderDelete.wrapAndApplyHeader(claim.buffer(), claim.offset(), header)
                    .instrumentId(instrumentId)
                    .sequenceNumber(sequenceNumber)
                    .orderId(orderId);
            claim.commit();
        }
        return toSendResult(result);
    }

    public SendResult publishSnapshotStart(long instrumentId, long sequenceNumber, long expectedOrderCount) {
        long result = publication.tryClaim(SNAPSHOT_START_LENGTH, claim);
        if (result > 0) {
            snapshotStart.wrapAndApplyHeader(claim.buffer(), claim.offset(), header)
                    .instrumentId(instrumentId)
                    .sequenceNumber(sequenceNumber)
                    .expectedOrderCount(expectedOrderCount);
            claim.commit();
        }
        return toSendResult(result);
    }

    public SendResult publishSnapshotOrder(long instrumentId, long orderId, Side side, long price, long quantity) {
        requireTradableSide(side);
        long result = publication.tryClaim(SNAPSHOT_ORDER_LENGTH, claim);
        if (result > 0) {
            snapshotOrder.wrapAndApplyHeader(claim.buffer(), claim.offset(), header)
                    .instrumentId(instrumentId)
                    .orderId(orderId)
                    .side(side)
                    .price(price)
                    .quantity(quantity);
            claim.commit();
        }
        return toSendResult(result);
    }

    public SendResult publishSnapshotEnd(long instrumentId, long sequenceNumber) {
        long result = publication.tryClaim(SNAPSHOT_END_LENGTH, claim);
        if (result > 0) {
            snapshotEnd.wrapAndApplyHeader(claim.buffer(), claim.offset(), header)
                    .instrumentId(instrumentId)
                    .sequenceNumber(sequenceNumber);
            claim.commit();
        }
        return toSendResult(result);
    }

    private static void requireTradableSide(Side side) {
        if (side != Side.BID && side != Side.ASK) {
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
