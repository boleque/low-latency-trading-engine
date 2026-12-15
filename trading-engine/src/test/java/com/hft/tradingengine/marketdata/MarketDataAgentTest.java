package com.hft.tradingengine.marketdata;

import java.util.ArrayList;
import java.util.List;

import org.junit.jupiter.api.Test;

import com.hft.transport.api.MessageReceiver;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

public class MarketDataAgentTest {

    private static final int FRAGMENT_LIMIT = 10;

    private final FakeMessageReceiver receiver = new FakeMessageReceiver();
    private final MarketDataAgent agent = new MarketDataAgent(receiver, FRAGMENT_LIMIT);

    @Test
    void shouldPollReceiverWithFragmentLimitAndReturnWorkCount() {
        receiver.fragmentsToReturn = 3;

        int workCount = agent.doWork();

        assertEquals(3, workCount);
        assertEquals(List.of(FRAGMENT_LIMIT), receiver.pollLimits);
    }

    @Test
    void shouldReturnZeroWhenThereIsNoWork() {
        receiver.fragmentsToReturn = 0;

        assertEquals(0, agent.doWork());
    }

    @Test
    void shouldCloseReceiverOnClose() {
        assertFalse(receiver.closed);

        agent.onClose();

        assertTrue(receiver.closed);
    }

    @Test
    void shouldHaveRoleName() {
        assertEquals("market-data", agent.roleName());
    }

    @Test
    void shouldRejectInvalidArguments() {
        assertThrows(NullPointerException.class, () -> new MarketDataAgent(null, FRAGMENT_LIMIT));
        assertThrows(IllegalArgumentException.class, () -> new MarketDataAgent(receiver, 0));
        assertThrows(IllegalArgumentException.class, () -> new MarketDataAgent(receiver, -1));
    }

    private static final class FakeMessageReceiver implements MessageReceiver {

        private final List<Integer> pollLimits = new ArrayList<>();
        private int fragmentsToReturn;
        private boolean closed;

        @Override
        public int poll(int fragmentLimit) {
            pollLimits.add(fragmentLimit);
            return fragmentsToReturn;
        }

        @Override
        public void close() {
            closed = true;
        }
    }
}
