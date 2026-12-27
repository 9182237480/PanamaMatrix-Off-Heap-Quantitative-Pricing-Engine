package com.panamamatrix.stream;

/** Mutable event object reused in-place by the Disruptor ring buffer. */
public final class MarketDataEvent {
    private int instrumentId;
    private long timestampNanos;
    private float bid;
    private float ask;

    public int instrumentId() {
        return instrumentId;
    }

    public long timestampNanos() {
        return timestampNanos;
    }

    public float bid() {
        return bid;
    }

    public float ask() {
        return ask;
    }

    void set(int instrumentId, long timestampNanos, float bid, float ask) {
        this.instrumentId = instrumentId;
        this.timestampNanos = timestampNanos;
        this.bid = bid;
        this.ask = ask;
    }
}
