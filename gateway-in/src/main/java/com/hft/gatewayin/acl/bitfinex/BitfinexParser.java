package com.hft.gatewayin.acl.bitfinex;

import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.List;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.DeserializationFeature;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;

public final class BitfinexParser {

    private static final String HEARTBEAT = "hb";
    private static final String RAW_BOOK = "R0";
    private static final int CHANNEL_MESSAGE_SIZE = 3;
    private static final int ORDER_SIZE = 3;

    private final ObjectMapper objectMapper = new ObjectMapper()
            .enable(DeserializationFeature.USE_BIG_DECIMAL_FOR_FLOATS);

    public BitfinexMessage parse(String json) {
        JsonNode node = readTree(json);
        if (node.isObject()) {
            return parseEvent(node, json);
        }
        if (!node.isArray() || node.size() != CHANNEL_MESSAGE_SIZE) {
            throw new BitfinexParseException("Unexpected Bitfinex message: " + json);
        }

        long chanId = requireLong(node.get(0), json);
        JsonNode payload = node.get(1);
        long sequence = requireLong(node.get(2), json);

        if (payload.isTextual()) {
            if (HEARTBEAT.equals(payload.textValue())) {
                return new Heartbeat(chanId, sequence);
            }
            throw new BitfinexParseException("Unsupported Bitfinex message: " + json);
        }
        if (!payload.isArray()) {
            throw new BitfinexParseException("Unexpected Bitfinex payload: " + json);
        }
        if (payload.isEmpty() || payload.get(0).isArray()) {
            return new BookSnapshot(chanId, parseOrders(payload, json), sequence);
        }
        return new BookUpdate(chanId, parseOrder(payload, json), sequence);
    }

    private JsonNode readTree(String json) {
        try {
            JsonNode node = objectMapper.readTree(json);
            if (node == null) {
                throw new BitfinexParseException("Empty Bitfinex message");
            }
            return node;
        } catch (JsonProcessingException e) {
            throw new BitfinexParseException("Malformed Bitfinex message: " + json, e);
        }
    }

    private static BitfinexMessage parseEvent(JsonNode node, String json) {
        String event = node.path("event").asText();
        return switch (event) {
            case "subscribed" -> parseSubscribed(node, json);
            case "conf" -> new ConfEvent(node.path("status").asText(), node.path("flags").asLong());
            case "error" -> new ErrorEvent(node.path("msg").asText(), node.path("code").asInt());
            default -> new OtherEvent(event);
        };
    }

    private static SubscribedEvent parseSubscribed(JsonNode node, String json) {
        String prec = node.path("prec").asText();
        if (!RAW_BOOK.equals(prec)) {
            throw new BitfinexParseException("Unsupported Bitfinex book precision: " + json);
        }
        JsonNode symbol = node.get("symbol");
        if (symbol == null || !symbol.isTextual()) {
            throw new BitfinexParseException("Missing Bitfinex symbol: " + json);
        }
        return new SubscribedEvent(requireLong(node.get("chanId"), json), symbol.textValue());
    }

    private static List<BitfinexOrder> parseOrders(JsonNode payload, String json) {
        List<BitfinexOrder> orders = new ArrayList<>(payload.size());
        for (JsonNode order : payload) {
            orders.add(parseOrder(order, json));
        }
        return orders;
    }

    private static BitfinexOrder parseOrder(JsonNode order, String json) {
        if (!order.isArray() || order.size() != ORDER_SIZE) {
            throw new BitfinexParseException("Unexpected Bitfinex order: " + json);
        }
        return new BitfinexOrder(
                requireLong(order.get(0), json),
                requireDecimal(order.get(1), json),
                requireDecimal(order.get(2), json));
    }

    private static long requireLong(JsonNode value, String json) {
        if (value == null || !value.isIntegralNumber() || !value.canConvertToLong()) {
            throw new BitfinexParseException("Expected integer, got " + value + " in " + json);
        }
        return value.longValue();
    }

    private static BigDecimal requireDecimal(JsonNode value, String json) {
        if (value == null || !value.isNumber()) {
            throw new BitfinexParseException("Expected number, got " + value + " in " + json);
        }
        return value.decimalValue();
    }
}
