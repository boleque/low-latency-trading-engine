package com.hft.gatewayout.acl.bitfinex;

import java.util.ArrayList;
import java.util.List;
import java.util.Objects;
import java.util.function.Supplier;

public final class BitfinexAuthMessageSupplier implements Supplier<List<String>> {

    private static final int DEAD_MAN_SWITCH = 4;
    private static final String NOTIFICATIONS = "notify";

    private final BitfinexMessageBuilder messageBuilder;
    private final BitfinexAuthSigner signer;
    private final String apiKey;
    private final List<String> filter;

    public BitfinexAuthMessageSupplier(
            BitfinexMessageBuilder messageBuilder,
            BitfinexAuthSigner signer,
            String apiKey,
            List<BitfinexInstrument> instruments) {
        this.messageBuilder = Objects.requireNonNull(messageBuilder, "messageBuilder");
        this.signer = Objects.requireNonNull(signer, "signer");
        this.apiKey = Objects.requireNonNull(apiKey, "apiKey");
        this.filter = filter(instruments);
    }

    @Override
    public List<String> get() {
        return List.of(messageBuilder.auth(apiKey, signer.sign(), DEAD_MAN_SWITCH, filter));
    }

    private static List<String> filter(List<BitfinexInstrument> instruments) {
        List<String> filter = new ArrayList<>();
        for (BitfinexInstrument instrument : instruments) {
            filter.add("trading-" + instrument.symbol());
            filter.add("wallet-exchange-" + instrument.baseCurrency());
        }
        filter.add(NOTIFICATIONS);
        return List.copyOf(filter);
    }
}
