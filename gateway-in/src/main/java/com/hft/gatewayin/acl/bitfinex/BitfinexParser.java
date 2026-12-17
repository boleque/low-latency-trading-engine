package com.hft.gatewayin.acl.bitfinex;

import java.util.ArrayList;
import java.util.List;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.DeserializationFeature;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;

public final class BitfinexParser {

    private static final String HEARTBEAT = "hb";

    private final ObjectMapper objectMapper = new ObjectMapper()
            .enable(DeserializationFeature.USE_BIG_DECIMAL_FOR_FLOATS);

    public BitfinexMessage parse(String json) throws JsonProcessingException {
        JsonNode node = objectMapper.readTree(json);
        if (node.isObject()) {
            return parseEvent(node);
        }

        long chanId = node.get(0).asLong();
        JsonNode payload = node.get(1);
        long sequence = node.get(node.size() - 1).asLong();

        if (payload.isTextual()) {
            if (HEARTBEAT.equals(payload.asText())) {
                return new Heartbeat(chanId, sequence);
            }
            throw new IllegalArgumentException("Unsupported Bitfinex message: " + json);
        }
        if (payload.isEmpty() || payload.get(0).isArray()) {
            return new BookSnapshot(chanId, parseOrders(payload), sequence);
        }
        return new BookUpdate(chanId, parseOrder(payload), sequence);
    }

    private static BitfinexMessage parseEvent(JsonNode node) {
        String event = node.path("event").asText();
        return switch (event) {
            case "subscribed" -> new SubscribedEvent(node.path("chanId").asLong(), node.path("symbol").asText());
            case "error" -> new ErrorEvent(node.path("msg").asText(), node.path("code").asInt());
            default -> new OtherEvent(event);
        };
    }

    private static List<BitfinexOrder> parseOrders(JsonNode payload) {
        List<BitfinexOrder> orders = new ArrayList<>(payload.size());
        for (JsonNode order : payload) {
            orders.add(parseOrder(order));
        }
        return orders;
    }

    private static BitfinexOrder parseOrder(JsonNode order) {
        return new BitfinexOrder(order.get(0).asLong(), order.get(1).decimalValue(), order.get(2).decimalValue());
    }
}
