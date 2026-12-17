package com.hft.gatewayin.acl.coinbase;

import com.fasterxml.jackson.annotation.JsonSubTypes;
import com.fasterxml.jackson.annotation.JsonTypeInfo;

@JsonTypeInfo(use = JsonTypeInfo.Id.NAME, property = "type")
@JsonSubTypes({
        @JsonSubTypes.Type(value = ReceivedMessage.class, name = "received"),
        @JsonSubTypes.Type(value = OpenMessage.class, name = "open"),
        @JsonSubTypes.Type(value = MatchMessage.class, name = "match"),
        @JsonSubTypes.Type(value = ChangeMessage.class, name = "change"),
        @JsonSubTypes.Type(value = DoneMessage.class, name = "done"),
        @JsonSubTypes.Type(value = ActivateMessage.class, name = "activate")
})
public sealed interface CoinbaseMessage
        permits ReceivedMessage, OpenMessage, MatchMessage, ChangeMessage, DoneMessage, ActivateMessage {

    String productId();

    long sequence();
}
