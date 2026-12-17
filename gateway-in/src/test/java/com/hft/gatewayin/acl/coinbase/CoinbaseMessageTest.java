package com.hft.gatewayin.acl.coinbase;

import java.util.List;

import org.junit.jupiter.api.Test;

import com.fasterxml.jackson.databind.ObjectMapper;

import static org.junit.jupiter.api.Assertions.assertEquals;

public class CoinbaseMessageTest {

    private final ObjectMapper objectMapper = new ObjectMapper();

    @Test
    void shouldReadReceivedMessage() throws Exception {
        String json = """
                {
                  "type": "received",
                  "time": "2014-11-07T08:19:27.028459Z",
                  "product_id": "BTC-USD",
                  "sequence": 10,
                  "order_id": "d50ec984-77a8-460a-b958-66f114b0de9b",
                  "size": "1.34",
                  "price": "502.1",
                  "side": "buy",
                  "order_type": "limit"
                }
                """;

        assertEquals(new ReceivedMessage("BTC-USD", 10L), read(json));
    }

    @Test
    void shouldReadOpenMessage() throws Exception {
        String json = """
                {
                  "type": "open",
                  "time": "2014-11-07T08:19:27.028459Z",
                  "product_id": "BTC-USD",
                  "sequence": 11,
                  "order_id": "d50ec984-77a8-460a-b958-66f114b0de9b",
                  "price": "502.1",
                  "remaining_size": "1.00",
                  "side": "buy"
                }
                """;

        assertEquals(new OpenMessage("BTC-USD", 11L, "d50ec984-77a8-460a-b958-66f114b0de9b",
                Side.BUY, "502.1", "1.00"), read(json));
    }

    @Test
    void shouldReadMatchMessage() throws Exception {
        String json = """
                {
                  "type": "match",
                  "trade_id": 10,
                  "sequence": 50,
                  "maker_order_id": "ac928c66-ca53-498f-9c13-a110027a60e8",
                  "taker_order_id": "132fb6ae-456b-4654-b4e0-d681ac05cea1",
                  "time": "2014-11-07T08:19:27.028459Z",
                  "product_id": "BTC-USD",
                  "size": "5.23512",
                  "price": "400.23",
                  "side": "sell"
                }
                """;

        assertEquals(new MatchMessage("BTC-USD", 50L, "ac928c66-ca53-498f-9c13-a110027a60e8",
                "132fb6ae-456b-4654-b4e0-d681ac05cea1", Side.SELL, "400.23", "5.23512"), read(json));
    }

    @Test
    void shouldReadChangeMessage() throws Exception {
        String json = """
                {
                  "type": "change",
                  "reason": "modify_order",
                  "time": "2014-11-07T08:19:27.028459Z",
                  "sequence": 80,
                  "order_id": "ac928c66-ca53-498f-9c13-a110027a60e8",
                  "side": "sell",
                  "product_id": "BTC-USD",
                  "old_size": "12.234412",
                  "new_size": "5.23512",
                  "price": "400.23"
                }
                """;

        assertEquals(new ChangeMessage("BTC-USD", 80L, "ac928c66-ca53-498f-9c13-a110027a60e8",
                Side.SELL, "400.23", "12.234412", "5.23512"), read(json));
    }

    @Test
    void shouldReadDoneMessage() throws Exception {
        String json = """
                {
                  "type": "done",
                  "time": "2014-11-07T08:19:27.028459Z",
                  "product_id": "BTC-USD",
                  "sequence": 90,
                  "price": "200.2",
                  "order_id": "d50ec984-77a8-460a-b958-66f114b0de9b",
                  "reason": "filled",
                  "side": "sell",
                  "remaining_size": "0"
                }
                """;

        assertEquals(new DoneMessage("BTC-USD", 90L, "d50ec984-77a8-460a-b958-66f114b0de9b",
                Side.SELL, "200.2", "0", "filled"), read(json));
    }

    @Test
    void shouldReadActivateMessage() throws Exception {
        String json = """
                {
                  "type": "activate",
                  "product_id": "BTC-USD",
                  "sequence": 95,
                  "timestamp": "1483736448.299000",
                  "order_id": "7b52009b-64fd-0a2a-49e6-d8a939753077",
                  "stop_type": "entry",
                  "side": "buy",
                  "stop_price": "80",
                  "size": "2",
                  "funds": "50",
                  "private": true
                }
                """;

        assertEquals(new ActivateMessage("BTC-USD", 95L), read(json));
    }

    @Test
    void shouldReadOrderBookSnapshot() throws Exception {
        String json = """
                {
                  "sequence": 3,
                  "bids": [
                    ["100.00", "0.2", "a1b2c3d4-0000-0000-0000-000000000001"],
                    ["100.00", "0.3", "a1b2c3d4-0000-0000-0000-000000000002"]
                  ],
                  "asks": [
                    ["101.00", "0.1", "a1b2c3d4-0000-0000-0000-000000000003"]
                  ],
                  "time": "2014-11-07T08:19:27.028459Z",
                  "auction_mode": false
                }
                """;

        assertEquals(new OrderBookSnapshot(3L,
                List.of(new SnapshotOrder("100.00", "0.2", "a1b2c3d4-0000-0000-0000-000000000001"),
                        new SnapshotOrder("100.00", "0.3", "a1b2c3d4-0000-0000-0000-000000000002")),
                List.of(new SnapshotOrder("101.00", "0.1", "a1b2c3d4-0000-0000-0000-000000000003"))),
                objectMapper.readValue(json, OrderBookSnapshot.class));
    }

    private CoinbaseMessage read(String json) throws Exception {
        return objectMapper.readValue(json, CoinbaseMessage.class);
    }
}
