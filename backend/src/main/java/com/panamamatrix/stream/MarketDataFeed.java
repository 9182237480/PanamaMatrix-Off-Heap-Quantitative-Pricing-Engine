package com.panamamatrix.stream;

import com.lmax.disruptor.BusySpinWaitStrategy;
import com.lmax.disruptor.EventHandler;
import com.lmax.disruptor.RingBuffer;
import com.lmax.disruptor.dsl.Disruptor;
import com.lmax.disruptor.dsl.ProducerType;

import java.util.Objects;
import java.util.concurrent.Executors;
import java.util.concurrent.atomic.AtomicLong;

/** Multi-producer market-data feed backed by a preallocated, lock-free Disruptor ring buffer. */
public final class MarketDataFeed implements AutoCloseable {
    private static final long CLOSED_BIT = Long.MIN_VALUE;
    private static final long ACTIVE_PUBLISHERS_MASK = Long.MAX_VALUE;

    @FunctionalInterface
    public interface Handler {
        /** The event is reused after this callback returns; copy values if they must be retained. */
        void onMarketData(MarketDataEvent event);
    }

    private final Disruptor<MarketDataEvent> disruptor;
    private volatile RingBuffer<MarketDataEvent> ringBuffer;
    private volatile boolean started;
    private volatile boolean closed;
    private final AtomicLong lifecycle = new AtomicLong();

    public MarketDataFeed(int ringBufferSize, Handler handler) {
        if (ringBufferSize < 2 || Integer.bitCount(ringBufferSize) != 1) {
            throw new IllegalArgumentException("Ring buffer size must be a power of two and at least 2");
        }
        Objects.requireNonNull(handler, "handler");
        EventHandler<MarketDataEvent> eventHandler = (event, sequence, endOfBatch) -> handler.onMarketData(event);
        this.disruptor = new Disruptor<>(MarketDataEvent::new, ringBufferSize,
                Executors.defaultThreadFactory(), ProducerType.MULTI, new BusySpinWaitStrategy());
        this.disruptor.handleEventsWith(eventHandler);
    }

    public synchronized void start() {
        if (closed) {
            throw new IllegalStateException("Feed is closed");
        }
        if (started) {
            throw new IllegalStateException("Feed has already been started");
        }
        ringBuffer = disruptor.start();
        started = true;
    }

    /** Publishes one validated quote without allocating a per-message event object. */
    public void publish(int instrumentId, long timestampNanos, float bid, float ask) {
        if (instrumentId < 0 || timestampNanos < 0 || !Float.isFinite(bid) || !Float.isFinite(ask)
                || bid < 0.0f || ask < bid) {
            throw new IllegalArgumentException("Invalid market-data quote");
        }
        beginPublish();
        try {
            RingBuffer<MarketDataEvent> ring = ringBuffer;
            long sequence = ring.next();
            try {
                ring.get(sequence).set(instrumentId, timestampNanos, bid, ask);
            } finally {
                ring.publish(sequence);
            }
        } finally {
            lifecycle.decrementAndGet();
        }
    }

    private void beginPublish() {
        while (true) {
            long state = lifecycle.get();
            if ((state & CLOSED_BIT) != 0 || !started || ringBuffer == null) {
                throw new IllegalStateException("Start the feed before publishing and do not publish after close");
            }
            if ((state & ACTIVE_PUBLISHERS_MASK) == ACTIVE_PUBLISHERS_MASK) {
                throw new IllegalStateException("Too many concurrent publishers");
            }
            if (lifecycle.compareAndSet(state, state + 1)) {
                return;
            }
        }
    }

    @Override
    public synchronized void close() {
        if (!closed) {
            closed = true;
            lifecycle.getAndUpdate(state -> state | CLOSED_BIT);
            if (started) {
                while ((lifecycle.get() & ACTIVE_PUBLISHERS_MASK) != 0) {
                    Thread.onSpinWait();
                }
                disruptor.shutdown();
            }
        }
    }
}
