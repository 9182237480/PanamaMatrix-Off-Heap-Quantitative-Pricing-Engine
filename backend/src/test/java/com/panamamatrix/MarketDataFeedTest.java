package com.panamamatrix;

import com.panamamatrix.stream.MarketDataFeed;
import org.junit.jupiter.api.Test;

import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class MarketDataFeedTest {
    @Test
    void deliversMarketDataThroughRingBuffer() throws InterruptedException {
        CountDownLatch received = new CountDownLatch(1);
        AtomicInteger receivedInstrument = new AtomicInteger(-1);
        try (MarketDataFeed feed = new MarketDataFeed(1024, event -> {
            receivedInstrument.set(event.instrumentId());
            assertEquals(99.5f, event.bid());
            assertEquals(100.0f, event.ask());
            received.countDown();
        })) {
            feed.start();
            feed.publish(42, 123456789L, 99.5f, 100.0f);
            assertTrue(received.await(2, TimeUnit.SECONDS));
            assertEquals(42, receivedInstrument.get());
        }
    }

    @Test
    void rejectsInvalidRingBufferSizeAndQuotes() {
        assertThrows(IllegalArgumentException.class, () -> new MarketDataFeed(1000, event -> { }));
        try (MarketDataFeed feed = new MarketDataFeed(8, event -> { })) {
            feed.start();
            assertThrows(IllegalArgumentException.class, () -> feed.publish(7, 0, 101.0f, 100.0f));
        }
    }
}
