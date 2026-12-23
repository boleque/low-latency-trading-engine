package com.hft.gatewayout.acl.bitfinex;

import java.util.ArrayList;
import java.util.List;
import java.util.Objects;

public final class BitfinexAuthMessageSupplier {

    private static final int DEAD_MAN_SWITCH = 4;
    private static final String NOTIFICATIONS = "notify";

    private final BitfinexAuthSigner signer;
    private final String apiKey;
    private final String filter;

    public BitfinexAuthMessageSupplier(BitfinexAuthSigner signer, String apiKey, List<BitfinexInstrument> instruments) {
        this.signer = Objects.requireNonNull(signer, "signer");
        this.apiKey = Objects.requireNonNull(apiKey, "apiKey");
        this.filter = filter(instruments);
    }

    public String create() {
        AuthSignature signature = signer.sign();
        return "{\"event\":\"auth\",\"apiKey\":\"" + apiKey
                + "\",\"authSig\":\"" + signature.signature()
                + "\",\"authNonce\":\"" + signature.nonce()
                + "\",\"authPayload\":\"" + signature.payload()
                + "\",\"dms\":" + DEAD_MAN_SWITCH
                + ",\"filter\":" + filter + "}";
    }

    private static String filter(List<BitfinexInstrument> instruments) {
        List<String> channels = new ArrayList<>();
        for (BitfinexInstrument instrument : instruments) {
            channels.add("\"trading-" + instrument.symbol() + "\"");
            channels.add("\"wallet-exchange-" + instrument.baseCurrency() + "\"");
        }
        channels.add("\"" + NOTIFICATIONS + "\"");
        return "[" + String.join(",", channels) + "]";
    }
}
