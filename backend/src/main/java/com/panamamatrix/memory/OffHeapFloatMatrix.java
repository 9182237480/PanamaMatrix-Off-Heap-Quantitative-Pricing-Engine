package com.panamamatrix.memory;

import java.lang.foreign.Arena;
import java.lang.foreign.MemorySegment;
import java.lang.foreign.ValueLayout;

/** A bounds-checked, row-major float matrix backed by native memory. */
public final class OffHeapFloatMatrix implements AutoCloseable {
    private final int rows;
    private final int columns;
    private final Arena arena;
    private final MemorySegment segment;
    private volatile boolean closed;

    public OffHeapFloatMatrix(int rows, int columns) {
        if (rows <= 0 || columns <= 0) {
            throw new IllegalArgumentException("Matrix dimensions must be positive");
        }
        this.rows = rows;
        this.columns = columns;
        long elements = Math.multiplyExact((long) rows, columns);
        long bytes = Math.multiplyExact(elements, Float.BYTES);
        this.arena = Arena.ofShared();
        try {
            this.segment = arena.allocate(bytes, Float.BYTES);
        } catch (RuntimeException | Error failure) {
            arena.close();
            throw failure;
        }
    }

    public int rows() {
        return rows;
    }

    public int columns() {
        return columns;
    }

    public long byteSize() {
        return segment.byteSize();
    }

    public float get(int row, int column) {
        checkIndex(row, column);
        return segment().get(ValueLayout.JAVA_FLOAT, byteOffset(row, column));
    }

    public void set(int row, int column, float value) {
        checkIndex(row, column);
        segment().set(ValueLayout.JAVA_FLOAT, byteOffset(row, column), value);
    }

    /**
     * Returns a borrowed segment for vector or native interop. Its lifetime is bounded by this matrix;
     * callers must not retain or access it after {@link #close()}.
     */
    public MemorySegment segment() {
        ensureOpen();
        return segment;
    }

    private long byteOffset(int row, int column) {
        return ((long) row * columns + column) * Float.BYTES;
    }

    private void checkIndex(int row, int column) {
        ensureOpen();
        if (row < 0 || row >= rows || column < 0 || column >= columns) {
            throw new IndexOutOfBoundsException(
                    "Index [" + row + ", " + column + "] outside " + rows + "x" + columns + " matrix");
        }
    }

    private void ensureOpen() {
        if (closed) {
            throw new IllegalStateException("Matrix is closed");
        }
    }

    @Override
    public void close() {
        if (!closed) {
            synchronized (this) {
                if (!closed) {
                    closed = true;
                    arena.close();
                }
            }
        }
    }
}
