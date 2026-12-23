package com.hft.gatewayout;

import java.net.URI;
import java.time.Duration;
import java.util.List;
import java.util.Objects;

import org.springframework.boot.context.properties.ConfigurationProperties;

import com.hft.gatewayout.acl.bitfinex.BitfinexInstrument;

@ConfigurationProperties("gateway-out.bitfinex")
public record BitfinexProperties(
        URI websocketUrl,
        Duration reconnectDelay,
        int inboundRingBufferCapacity,
        List<BitfinexInstrument> instruments) {

    public BitfinexProperties {
        Objects.requireNonNull(websocketUrl, "websocketUrl");
        Objects.requireNonNull(reconnectDelay, "reconnectDelay");
        if (inboundRingBufferCapacity <= 0) {
            throw new IllegalArgumentException("inboundRingBufferCapacity must be positive: " + inboundRingBufferCapacity);
        }
        if (instruments == null || instruments.isEmpty()) {
            throw new IllegalArgumentException("instruments must not be empty");
        }
        instruments = List.copyOf(instruments);
    }
}
