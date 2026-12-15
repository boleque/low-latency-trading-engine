package com.hft.tradingengine.marketdata;

import io.aeron.Aeron;
import io.aeron.CommonContext;
import io.aeron.driver.MediaDriver;
import io.aeron.driver.ThreadingMode;
import org.agrona.CloseHelper;

public final class AeronResources implements AutoCloseable {

    private final MediaDriver mediaDriver;
    private final Aeron aeron;

    private AeronResources(MediaDriver mediaDriver, Aeron aeron) {
        this.mediaDriver = mediaDriver;
        this.aeron = aeron;
    }

    public static AeronResources connect(MarketDataProperties properties) {
        String aeronDirectoryName = properties.aeronDirectoryName() == null || properties.aeronDirectoryName().isBlank()
                ? CommonContext.getAeronDirectoryName()
                : properties.aeronDirectoryName();

        MediaDriver mediaDriver = null;
        if (properties.embeddedMediaDriver()) {
            mediaDriver = MediaDriver.launch(new MediaDriver.Context()
                    .aeronDirectoryName(aeronDirectoryName)
                    .threadingMode(ThreadingMode.SHARED)
                    .dirDeleteOnShutdown(true));
        }

        try {
            Aeron aeron = Aeron.connect(new Aeron.Context().aeronDirectoryName(aeronDirectoryName));
            return new AeronResources(mediaDriver, aeron);
        } catch (RuntimeException e) {
            CloseHelper.quietClose(mediaDriver);
            throw e;
        }
    }

    public Aeron aeron() {
        return aeron;
    }

    @Override
    public void close() {
        CloseHelper.closeAll(aeron, mediaDriver);
    }
}
