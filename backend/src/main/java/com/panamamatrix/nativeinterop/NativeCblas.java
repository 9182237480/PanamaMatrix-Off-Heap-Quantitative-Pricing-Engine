package com.panamamatrix.nativeinterop;

import java.lang.foreign.Arena;
import java.lang.foreign.FunctionDescriptor;
import java.lang.foreign.Linker;
import java.lang.foreign.MemoryLayout;
import java.lang.foreign.MemorySegment;
import java.lang.foreign.SymbolLookup;
import java.lang.invoke.MethodHandle;
import java.nio.file.Path;
import java.util.Objects;

/** Optional, direct Project Panama downcall binding for the CBLAS row-major sgemm function. */
public final class NativeCblas implements AutoCloseable {
    private static final int CBLAS_ROW_MAJOR = 101;
    private static final int CBLAS_NO_TRANS = 111;

    private final Arena libraryArena;
    private final MethodHandle sgemm;
    private volatile boolean closed;

    private NativeCblas(Arena libraryArena, MethodHandle sgemm) {
        this.libraryArena = libraryArena;
        this.sgemm = sgemm;
    }

    /** Loads a shared library that exports the standard CBLAS symbol {@code cblas_sgemm}. */
    public static NativeCblas load(Path libraryPath) {
        Objects.requireNonNull(libraryPath, "libraryPath");
        Linker linker = Linker.nativeLinker();
        Arena arena = Arena.ofShared();
        try {
            SymbolLookup library = SymbolLookup.libraryLookup(libraryPath, arena);
            MemorySegment symbol = library.find("cblas_sgemm")
                    .orElseThrow(() -> new IllegalArgumentException("Library does not export cblas_sgemm: " + libraryPath));
            MemoryLayout cInt = linker.canonicalLayouts().get("int");
            MemoryLayout cFloat = linker.canonicalLayouts().get("float");
            MemoryLayout cPointer = linker.canonicalLayouts().get("void*");
            if (cInt == null || cFloat == null || cPointer == null) {
                throw new IllegalStateException("Native ABI is missing required C type layouts");
            }
            FunctionDescriptor descriptor = FunctionDescriptor.ofVoid(
                    cInt, cInt, cInt, cInt, cInt, cInt,
                    cFloat, cPointer, cInt, cPointer, cInt, cFloat, cPointer, cInt);
            MethodHandle handle = linker.downcallHandle(symbol, descriptor);
            return new NativeCblas(arena, handle);
        } catch (RuntimeException | Error failure) {
            arena.close();
            throw failure;
        }
    }

    /**
     * Calls CBLAS sgemm with row-major, non-transposed matrices: C = alpha*A*B + beta*C.
     * The supplied native segments must remain valid for the duration of this call.
     */
    public void sgemm(int m, int n, int k, float alpha,
                      MemorySegment a, int lda, MemorySegment b, int ldb,
                      float beta, MemorySegment c, int ldc) {
        ensureOpen();
        if (m <= 0 || n <= 0 || k <= 0 || lda < k || ldb < n || ldc < n) {
            throw new IllegalArgumentException("Invalid CBLAS dimensions or leading dimensions");
        }
        requireCapacity(a, (long) (m - 1) * lda + k, "A");
        requireCapacity(b, (long) (k - 1) * ldb + n, "B");
        requireCapacity(c, (long) (m - 1) * ldc + n, "C");
        try {
            sgemm.invokeExact(CBLAS_ROW_MAJOR, CBLAS_NO_TRANS, CBLAS_NO_TRANS,
                    m, n, k, alpha, a, lda, b, ldb, beta, c, ldc);
        } catch (Throwable failure) {
            if (failure instanceof RuntimeException runtimeException) {
                throw runtimeException;
            }
            if (failure instanceof Error error) {
                throw error;
            }
            throw new IllegalStateException("Native cblas_sgemm call failed", failure);
        }
    }

    private static void requireCapacity(MemorySegment segment, long requiredFloats, String name) {
        Objects.requireNonNull(segment, name);
        if (!segment.isNative() || segment.byteSize() < Math.multiplyExact(requiredFloats, Float.BYTES)) {
            throw new IllegalArgumentException(name + " must be a sufficiently large native memory segment");
        }
    }

    private void ensureOpen() {
        if (closed) {
            throw new IllegalStateException("Native CBLAS binding is closed");
        }
    }

    @Override
    public void close() {
        if (!closed) {
            synchronized (this) {
                if (!closed) {
                    closed = true;
                    libraryArena.close();
                }
            }
        }
    }
}
