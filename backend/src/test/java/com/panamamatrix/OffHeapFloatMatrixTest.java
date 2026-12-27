package com.panamamatrix;

import com.panamamatrix.memory.OffHeapFloatMatrix;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

class OffHeapFloatMatrixTest {
    @Test
    void storesAndRetrievesValuesAndChecksBounds() {
        try (OffHeapFloatMatrix matrix = new OffHeapFloatMatrix(2, 3)) {
            matrix.set(1, 2, 42.5f);
            assertEquals(42.5f, matrix.get(1, 2));
            assertEquals(24L, matrix.byteSize());
            assertThrows(IndexOutOfBoundsException.class, () -> matrix.get(2, 0));
        }
    }

    @Test
    void rejectsUseAfterClose() {
        OffHeapFloatMatrix matrix = new OffHeapFloatMatrix(1, 1);
        matrix.close();
        assertThrows(IllegalStateException.class, () -> matrix.get(0, 0));
        assertThrows(IllegalStateException.class, matrix::segment);
    }
}
