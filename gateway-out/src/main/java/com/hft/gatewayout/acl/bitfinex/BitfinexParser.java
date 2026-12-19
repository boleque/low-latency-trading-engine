package com.hft.gatewayout.acl.bitfinex;

import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.List;
import java.util.function.BiFunction;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.DeserializationFeature;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;

public final class BitfinexParser {

    private static final long AUTH_CHANNEL_ID = 0;
    private static final String HEARTBEAT = "hb";
    private static final int HEARTBEAT_SIZE = 2;
    private static final int CHANNEL_MESSAGE_SIZE = 3;
    private static final int ORDER_MIN_SIZE = 18;
    private static final int TRADE_MIN_SIZE = 12;
    private static final int WALLET_MIN_SIZE = 5;
    private static final int NOTIFICATION_MIN_SIZE = 8;

    private final ObjectMapper objectMapper = new ObjectMapper()
            .enable(DeserializationFeature.USE_BIG_DECIMAL_FOR_FLOATS);

    public BitfinexMessage parse(String json) {
        JsonNode node = readTree(json);
        if (node.isObject()) {
            return parseEvent(node);
        }
        if (!node.isArray() || node.size() < HEARTBEAT_SIZE) {
            throw new BitfinexParseException("Unexpected Bitfinex message: " + json);
        }
        if (requireLong(node.get(0), json) != AUTH_CHANNEL_ID) {
            throw new BitfinexParseException("Unexpected Bitfinex channel: " + json);
        }

        String type = requireText(node.get(1), json);
        if (HEARTBEAT.equals(type) && node.size() == HEARTBEAT_SIZE) {
            return new Heartbeat();
        }
        if (node.size() != CHANNEL_MESSAGE_SIZE) {
            throw new BitfinexParseException("Unexpected Bitfinex message: " + json);
        }

        JsonNode payload = node.get(2);
        return switch (type) {
            case "os" -> new OrderSnapshot(parseList(payload, json, BitfinexParser::parseOrder));
            case "on" -> new OrderNew(parseOrder(payload, json));
            case "ou" -> new OrderUpdate(parseOrder(payload, json));
            case "oc" -> new OrderClosed(parseOrder(payload, json));
            case "te" -> new TradeExecuted(parseTrade(payload, json));
            case "tu" -> new TradeUpdate(parseTrade(payload, json));
            case "ws" -> new WalletSnapshot(parseList(payload, json, BitfinexParser::parseWallet));
            case "wu" -> new WalletUpdate(parseWallet(payload, json));
            case "n" -> parseNotification(payload, json);
            case "ps", "pn", "pu", "pc" -> new OtherEvent(type);
            default -> throw new BitfinexParseException("Unsupported Bitfinex message: " + json);
        };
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

    private static BitfinexMessage parseEvent(JsonNode node) {
        String event = node.path("event").asText();
        return switch (event) {
            case "auth" -> new AuthEvent(node.path("status").asText(), node.path("msg").asText(), node.path("code").asInt());
            case "error" -> new ErrorEvent(node.path("msg").asText(), node.path("code").asInt());
            default -> new OtherEvent(event);
        };
    }

    private static <T> List<T> parseList(JsonNode payload, String json, BiFunction<JsonNode, String, T> parser) {
        if (!payload.isArray()) {
            throw new BitfinexParseException("Unexpected Bitfinex payload: " + json);
        }
        List<T> items = new ArrayList<>(payload.size());
        for (JsonNode item : payload) {
            items.add(parser.apply(item, json));
        }
        return items;
    }

    private static BitfinexOrder parseOrder(JsonNode order, String json) {
        requireArray(order, ORDER_MIN_SIZE, json);
        return parseOrder(order, requireLong(order.get(0), json), json);
    }

    private static BitfinexOrder parseOrder(JsonNode order, long id, String json) {
        return new BitfinexOrder(
                id,
                requireLong(order.get(2), json),
                requireText(order.get(3), json),
                requireDecimal(order.get(6), json),
                requireDecimal(order.get(7), json),
                requireText(order.get(8), json),
                requireText(order.get(13), json),
                requireDecimal(order.get(16), json),
                requireDecimal(order.get(17), json));
    }

    private static BitfinexTrade parseTrade(JsonNode trade, String json) {
        requireArray(trade, TRADE_MIN_SIZE, json);
        return new BitfinexTrade(
                requireLong(trade.get(0), json),
                requireText(trade.get(1), json),
                requireLong(trade.get(3), json),
                requireDecimal(trade.get(4), json),
                requireDecimal(trade.get(5), json),
                requireLong(trade.get(8), json) == 1,
                optionalDecimal(trade.get(9), json),
                optionalText(trade.get(10), json),
                requireLong(trade.get(11), json));
    }

    private static BitfinexWallet parseWallet(JsonNode wallet, String json) {
        requireArray(wallet, WALLET_MIN_SIZE, json);
        return new BitfinexWallet(
                requireText(wallet.get(0), json),
                requireText(wallet.get(1), json),
                requireDecimal(wallet.get(2), json),
                optionalDecimal(wallet.get(4), json));
    }

    private static Notification parseNotification(JsonNode notification, String json) {
        requireArray(notification, NOTIFICATION_MIN_SIZE, json);
        String type = requireText(notification.get(1), json);
        JsonNode info = notification.get(4);
        BitfinexOrder order = type.startsWith("o") && info.isArray() ? parseNotificationOrder(info, json) : null;
        return new Notification(
                type,
                requireText(notification.get(6), json),
                optionalText(notification.get(7), json),
                order);
    }

    private static BitfinexOrder parseNotificationOrder(JsonNode order, String json) {
        requireArray(order, ORDER_MIN_SIZE, json);
        JsonNode id = order.get(0);
        return parseOrder(order, id.isNull() ? 0 : requireLong(id, json), json);
    }

    private static void requireArray(JsonNode value, int minSize, String json) {
        if (value == null || !value.isArray() || value.size() < minSize) {
            throw new BitfinexParseException("Expected array of at least " + minSize + " elements, got " + value + " in " + json);
        }
    }

    private static long requireLong(JsonNode value, String json) {
        if (value == null || !value.isIntegralNumber() || !value.canConvertToLong()) {
            throw new BitfinexParseException("Expected integer, got " + value + " in " + json);
        }
        return value.longValue();
    }

    private static String requireText(JsonNode value, String json) {
        if (value == null || !value.isTextual()) {
            throw new BitfinexParseException("Expected string, got " + value + " in " + json);
        }
        return value.textValue();
    }

    private static String optionalText(JsonNode value, String json) {
        return value == null || value.isNull() ? null : requireText(value, json);
    }

    private static BigDecimal requireDecimal(JsonNode value, String json) {
        if (value == null || !value.isNumber()) {
            throw new BitfinexParseException("Expected number, got " + value + " in " + json);
        }
        return value.decimalValue();
    }

    private static BigDecimal optionalDecimal(JsonNode value, String json) {
        return value == null || value.isNull() ? null : requireDecimal(value, json);
    }
}
