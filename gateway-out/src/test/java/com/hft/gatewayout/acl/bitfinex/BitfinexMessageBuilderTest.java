package com.hft.gatewayout.acl.bitfinex;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

import java.lang.management.ManagementFactory;
import java.util.List;

import org.agrona.concurrent.UnsafeBuffer;
import org.junit.jupiter.api.Test;

class BitfinexMessageBuilderTest {

    private static final long BTC_USD = 1;

    private final BitfinexMessageBuilder builder =
            new BitfinexMessageBuilder(List.of(new BitfinexInstrument("tBTCUSD", "BTC", BTC_USD)));
    private final UnsafeBuffer buffer = new UnsafeBuffer(new byte[512]);

    @Test
    void shouldBuildNewOrder() {
        int length = builder.newOrder(buffer, 0, 7, BTC_USD, 1_000_000L, 6_500_050_000_000L,
                BitfinexMessageBuilder.POST_ONLY_FLAG);

        assertEquals("[0,\"on\",null,{\"cid\":7,\"type\":\"EXCHANGE LIMIT\",\"symbol\":\"tBTCUSD\",\"amount\":\"0.01\",\"price\":\"65000.5\",\"flags\":4096}]",
                text(length));
    }

    @Test
    void shouldBuildSellOrderWithIntegerPrice() {
        int length = builder.newOrder(buffer, 0, 8, BTC_USD, -1L, 10_000_000_000_000L, 0);

        assertEquals("[0,\"on\",null,{\"cid\":8,\"type\":\"EXCHANGE LIMIT\",\"symbol\":\"tBTCUSD\",\"amount\":\"-0.00000001\",\"price\":\"100000\",\"flags\":0}]",
                text(length));
    }

    @Test
    void shouldRejectUnknownInstrument() {
        assertThrows(IllegalArgumentException.class, () -> builder.newOrder(buffer, 0, 1, 99, 1, 1, 0));
    }

    @Test
    void shouldBuildCancelOrder() {
        int length = builder.cancelOrder(buffer, 0, 1185815098L);

        assertEquals("[0,\"oc\",null,{\"id\":1185815098}]", text(length));
    }

    @Test
    void shouldBuildAuth() {
        String message = builder.auth("key", new AuthSignature("1", "AUTH1", "sig"), 4,
                List.of("trading-tBTCUSD", "wallet-exchange-BTC", "notify"));

        assertEquals("{\"event\":\"auth\",\"apiKey\":\"key\",\"authSig\":\"sig\",\"authNonce\":\"1\",\"authPayload\":\"AUTH1\","
                + "\"dms\":4,\"filter\":[\"trading-tBTCUSD\",\"wallet-exchange-BTC\",\"notify\"]}", message);
    }

    @Test
    void shouldNotAllocateWhileBuildingOrders() {
        com.sun.management.ThreadMXBean threads = (com.sun.management.ThreadMXBean) ManagementFactory.getThreadMXBean();
        for (int i = 0; i < 20_000; i++) {
            builder.newOrder(buffer, 0, i, BTC_USD, 1_000_000L, 6_500_050_000_000L, 0);
            builder.cancelOrder(buffer, 0, i);
        }
        long before = threads.getCurrentThreadAllocatedBytes();
        for (int i = 0; i < 20_000; i++) {
            builder.newOrder(buffer, 0, i, BTC_USD, 1_000_000L, 6_500_050_000_000L, 0);
            builder.cancelOrder(buffer, 0, i);
        }
        long allocated = threads.getCurrentThreadAllocatedBytes() - before;

        assertEquals(0, allocated);
    }

    private String text(int length) {
        return buffer.getStringWithoutLengthAscii(0, length);
    }
}
