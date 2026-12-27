package com.panamamatrix;

import com.panamamatrix.math.VectorMatrixMultiplier;
import com.panamamatrix.memory.OffHeapFloatMatrix;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;

class VectorMatrixMultiplierTest {
    @Test
    void multipliesOffHeapMatricesAndHandlesVectorTail() {
        try (OffHeapFloatMatrix a = new OffHeapFloatMatrix(2, 3);
             OffHeapFloatMatrix b = new OffHeapFloatMatrix(3, 9);
             OffHeapFloatMatrix c = new OffHeapFloatMatrix(2, 9)) {
            for (int i = 0; i < a.rows(); i++) {
                for (int k = 0; k < a.columns(); k++) {
                    a.set(i, k, i + k + 1.0f);
                }
            }
            for (int k = 0; k < b.rows(); k++) {
                for (int j = 0; j < b.columns(); j++) {
                    b.set(k, j, k - j * 0.25f);
                }
            }

            VectorMatrixMultiplier.multiply(a, b, c);
            for (int i = 0; i < c.rows(); i++) {
                for (int j = 0; j < c.columns(); j++) {
                    float expected = 0.0f;
                    for (int k = 0; k < a.columns(); k++) {
                        expected += a.get(i, k) * b.get(k, j);
                    }
                    assertEquals(expected, c.get(i, j), 1e-5f);
                }
            }
        }
    }
}
