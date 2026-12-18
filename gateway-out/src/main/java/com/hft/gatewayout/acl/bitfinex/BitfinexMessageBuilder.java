package com.hft.gatewayout.acl.bitfinex;

import java.io.UncheckedIOException;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ArrayNode;
import com.fasterxml.jackson.databind.node.ObjectNode;

public final class BitfinexMessageBuilder {

    private static final int AUTH_CHANNEL_ID = 0;

    private final ObjectMapper objectMapper = new ObjectMapper();

    public String auth(AuthRequest request) {
        ObjectNode message = objectMapper.createObjectNode()
                .put("event", "auth")
                .put("apiKey", request.apiKey())
                .put("authSig", request.authSig())
                .put("authNonce", request.authNonce())
                .put("authPayload", request.authPayload())
                .put("dms", request.dms());
        ArrayNode filter = message.putArray("filter");
        request.filter().forEach(filter::add);
        return write(message);
    }

    public String newOrder(NewOrderRequest request) {
        ArrayNode message = command(BitfinexCommand.NEW_ORDER);
        message.addObject()
                .put("cid", request.cid())
                .put("type", request.type())
                .put("symbol", request.symbol())
                .put("amount", request.amount().toPlainString())
                .put("price", request.price().toPlainString());
        return write(message);
    }

    public String cancelOrder(CancelOrderRequest request) {
        ArrayNode message = command(BitfinexCommand.CANCEL_ORDER);
        message.addObject()
                .put("id", request.id());
        return write(message);
    }

    private ArrayNode command(BitfinexCommand command) {
        return objectMapper.createArrayNode()
                .add(AUTH_CHANNEL_ID)
                .add(command.code())
                .addNull();
    }

    private String write(JsonNode message) {
        try {
            return objectMapper.writeValueAsString(message);
        } catch (JsonProcessingException e) {
            throw new UncheckedIOException(e);
        }
    }
}
