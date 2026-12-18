package com.hft.tradingengine.marketdata;

import ch.qos.logback.classic.Logger;
import ch.qos.logback.classic.spi.ILoggingEvent;
import ch.qos.logback.core.read.ListAppender;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.slf4j.LoggerFactory;

import com.hft.tradingengine.strategy.Direction;

import static org.junit.jupiter.api.Assertions.assertEquals;

public class LoggingSignalListenerTest {

    private final Logger logger = (Logger) LoggerFactory.getLogger(LoggingSignalListener.class);
    private final ListAppender<ILoggingEvent> appender = new ListAppender<>();

    @BeforeEach
    void attachAppender() {
        appender.start();
        logger.addAppender(appender);
    }

    @AfterEach
    void detachAppender() {
        logger.detachAppender(appender);
    }

    @Test
    void shouldLogSignal() {
        new LoggingSignalListener().onSignal(7L, Direction.BUY, 0.8, 100L, 101L);

        assertEquals(1, appender.list.size());
        assertEquals("Signal instrumentId=7 direction=BUY strength=0.8 bestBidPrice=100 bestAskPrice=101", appender.list.get(0).getFormattedMessage());
    }
}
