package com.panamamatrix.math;

import com.panamamatrix.memory.OffHeapFloatMatrix;
import jdk.incubator.vector.FloatVector;
import jdk.incubator.vector.VectorMask;
import jdk.incubator.vector.VectorSpecies;

import java.lang.foreign.MemorySegment;
import java.lang.foreign.ValueLayout;
import java.nio.ByteOrder;

/** Row-major matrix multiplication using 256-bit vectors over contiguous output columns. */
public final class VectorMatrixMultiplier {
    private static final VectorSpecies<Float> SPECIES = FloatVector.SPECIES_256;

    private VectorMatrixMultiplier() {
    }

    /** Computes C = A * B. All matrices are row-major, and C must not alias either input. */
    public static void multiply(OffHeapFloatMatrix a, OffHeapFloatMatrix b, OffHeapFloatMatrix c) {
        if (a.columns() != b.rows()) {
            throw new IllegalArgumentException("A.columns must equal B.rows");
        }
        if (c.rows() != a.rows() || c.columns() != b.columns()) {
            throw new IllegalArgumentException("Output matrix has the wrong dimensions");
        }
        if (c == a || c == b) {
            throw new IllegalArgumentException("Output matrix must not alias either input");
        }

        MemorySegment aSegment = a.segment();
        MemorySegment bSegment = b.segment();
        MemorySegment cSegment = c.segment();
        int outputColumns = b.columns();
        long rowBytes = (long) outputColumns * Float.BYTES;

        for (int i = 0; i < a.rows(); i++) {
            for (int j = 0; j < outputColumns; j += SPECIES.length()) {
                VectorMask<Float> mask = SPECIES.indexInRange(j, outputColumns);
                FloatVector sum = FloatVector.zero(SPECIES);
                for (int k = 0; k < a.columns(); k++) {
                    float aik = aSegment.get(ValueLayout.JAVA_FLOAT,
                            ((long) i * a.columns() + k) * Float.BYTES);
                    long bOffset = ((long) k * outputColumns + j) * Float.BYTES;
                    FloatVector bValues = FloatVector.fromMemorySegment(
                            SPECIES, bSegment, bOffset, ByteOrder.nativeOrder(), mask);
                    sum = bValues.fma(FloatVector.broadcast(SPECIES, aik), sum);
                }
                long cOffset = (long) i * rowBytes + (long) j * Float.BYTES;
                sum.intoMemorySegment(cSegment, cOffset, ByteOrder.nativeOrder(), mask);
            }
        }
    }
}
