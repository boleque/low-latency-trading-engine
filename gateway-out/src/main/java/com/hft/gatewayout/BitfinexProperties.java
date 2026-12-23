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
        List<BitfinexInstrument> instruments,
        String apiKey,
        String apiSecret) {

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
        if (apiKey == null || apiKey.isBlank()) {
            throw new IllegalArgumentException("apiKey must not be blank");
        }
        if (apiSecret == null || apiSecret.isBlank()) {
            throw new IllegalArgumentException("apiSecret must not be blank");
        }
    }

    @Override
    public String toString() {
        return "BitfinexProperties[websocketUrl=" + websocketUrl
                + ", reconnectDelay=" + reconnectDelay
                + ", inboundRingBufferCapacity=" + inboundRingBufferCapacity
                + ", instruments=" + instruments
                + ", apiKey=***, apiSecret=***]";
    }
}
