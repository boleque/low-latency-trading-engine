package com.hft.gatewayin.marketdata;

import java.util.Objects;
import java.util.function.Supplier;

import org.agrona.concurrent.IdleStrategy;

import com.hft.marketdata.MarketDataListener;
import com.hft.marketdata.MarketDataPublisher;
import com.hft.marketdata.sbe.Side;
import com.hft.transport.SendResult;

public final class PublishingMarketDataListener implements MarketDataListener {

    private final MarketDataPublisher publisher;
    private final IdleStrategy idleStrategy;

    public PublishingMarketDataListener(MarketDataPublisher publisher, IdleStrategy idleStrategy) {
        this.publisher = Objects.requireNonNull(publisher, "publisher");
        this.idleStrategy = Objects.requireNonNull(idleStrategy, "idleStrategy");
    }

    @Override
    public void onOrderAdd(long instrumentId, long sequenceNumber, long orderId, Side side, long price, long quantity) {
        publish(() -> publisher.publishOrderAdd(instrumentId, sequenceNumber, orderId, side, price, quantity));
    }

    @Override
    public void onOrderModify(long instrumentId, long sequenceNumber, long orderId, long quantity) {
        publish(() -> publisher.publishOrderModify(instrumentId, sequenceNumber, orderId, quantity));
    }

    @Override
    public void onOrderDelete(long instrumentId, long sequenceNumber, long orderId) {
        publish(() -> publisher.publishOrderDelete(instrumentId, sequenceNumber, orderId));
    }

    @Override
    public void onSnapshotStart(long instrumentId, long sequenceNumber, long expectedOrderCount) {
        publish(() -> publisher.publishSnapshotStart(instrumentId, sequenceNumber, expectedOrderCount));
    }

    @Override
    public void onSnapshotOrder(long instrumentId, long orderId, Side side, long price, long quantity) {
        publish(() -> publisher.publishSnapshotOrder(instrumentId, orderId, side, price, quantity));
    }

    @Override
    public void onSnapshotEnd(long instrumentId, long sequenceNumber) {
        publish(() -> publisher.publishSnapshotEnd(instrumentId, sequenceNumber));
    }

    @Override
    public void onUnknown(int schemaId, int templateId) {
    }

    @Override
    public void onMalformed(int templateId, int length) {
    }

    private void publish(Supplier<SendResult> send) {
        idleStrategy.reset();
        SendResult result = send.get();
        while (result == SendResult.RETRY_LATER) {
            idleStrategy.idle();
            result = send.get();
        }
        if (result != SendResult.ACCEPTED) {
            throw new IllegalStateException("Market data publication failed: " + result);
        }
    }
}
