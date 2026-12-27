package com.panamamatrix;

import com.panamamatrix.math.BlackScholesReference;
import com.panamamatrix.math.BlackScholesVectorEngine;
import com.panamamatrix.memory.OffHeapFloatMatrix;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

class BlackScholesVectorEngineTest {
    private final BlackScholesVectorEngine engine = new BlackScholesVectorEngine();

    @Test
    void pricesCallsAndPutsIncludingMaskedTailAgainstScalarReference() {
        int count = 13; // not a multiple of the eight-lane FloatVector species
        try (OffHeapFloatMatrix input = new OffHeapFloatMatrix(BlackScholesVectorEngine.INPUT_ROWS, count);
             OffHeapFloatMatrix output = new OffHeapFloatMatrix(BlackScholesVectorEngine.OUTPUT_ROWS, count)) {
            for (int i = 0; i < count; i++) {
                input.set(BlackScholesVectorEngine.SPOT, i, 80.0f + i * 2.0f);
                input.set(BlackScholesVectorEngine.STRIKE, i, 95.0f);
                input.set(BlackScholesVectorEngine.TIME_TO_EXPIRY, i, 0.5f + i * 0.1f);
                input.set(BlackScholesVectorEngine.RISK_FREE_RATE, i, 0.03f);
                input.set(BlackScholesVectorEngine.VOLATILITY, i, 0.20f + (i % 3) * 0.03f);
                input.set(BlackScholesVectorEngine.DIVIDEND_YIELD, i, 0.01f);
                input.set(BlackScholesVectorEngine.IS_CALL, i, (i & 1) == 0 ? 1.0f : 0.0f);
            }

            engine.price(input, output);
            for (int i = 0; i < count; i++) {
                boolean call = (i & 1) == 0;
                BlackScholesReference.Result expected = BlackScholesReference.price(
                        input.get(BlackScholesVectorEngine.SPOT, i),
                        input.get(BlackScholesVectorEngine.STRIKE, i),
                        input.get(BlackScholesVectorEngine.TIME_TO_EXPIRY, i),
                        input.get(BlackScholesVectorEngine.RISK_FREE_RATE, i),
                        input.get(BlackScholesVectorEngine.VOLATILITY, i),
                        input.get(BlackScholesVectorEngine.DIVIDEND_YIELD, i), call);
                assertEquals(expected.price(), output.get(BlackScholesVectorEngine.PRICE, i), 0.002);
                assertEquals(expected.delta(), output.get(BlackScholesVectorEngine.DELTA, i), 0.001);
                assertEquals(expected.gamma(), output.get(BlackScholesVectorEngine.GAMMA, i), 0.001);
            }
        }
    }

    @Test
    void matchesStandardAtTheMoneyCall() {
        try (OffHeapFloatMatrix input = new OffHeapFloatMatrix(BlackScholesVectorEngine.INPUT_ROWS, 1);
             OffHeapFloatMatrix output = new OffHeapFloatMatrix(BlackScholesVectorEngine.OUTPUT_ROWS, 1)) {
            input.set(BlackScholesVectorEngine.SPOT, 0, 100.0f);
            input.set(BlackScholesVectorEngine.STRIKE, 0, 100.0f);
            input.set(BlackScholesVectorEngine.TIME_TO_EXPIRY, 0, 1.0f);
            input.set(BlackScholesVectorEngine.RISK_FREE_RATE, 0, 0.05f);
            input.set(BlackScholesVectorEngine.VOLATILITY, 0, 0.20f);
            input.set(BlackScholesVectorEngine.DIVIDEND_YIELD, 0, 0.0f);
            input.set(BlackScholesVectorEngine.IS_CALL, 0, 1.0f);
            engine.price(input, output);
            assertEquals(10.4506, output.get(BlackScholesVectorEngine.PRICE, 0), 0.002);
            assertEquals(0.6368, output.get(BlackScholesVectorEngine.DELTA, 0), 0.001);
            assertEquals(0.0188, output.get(BlackScholesVectorEngine.GAMMA, 0), 0.001);
        }
    }

    @Test
    void rejectsInvalidOptionInputsBeforePricing() {
        try (OffHeapFloatMatrix input = new OffHeapFloatMatrix(BlackScholesVectorEngine.INPUT_ROWS, 1);
             OffHeapFloatMatrix output = new OffHeapFloatMatrix(BlackScholesVectorEngine.OUTPUT_ROWS, 1)) {
            input.set(BlackScholesVectorEngine.SPOT, 0, -1.0f);
            input.set(BlackScholesVectorEngine.STRIKE, 0, 100.0f);
            input.set(BlackScholesVectorEngine.TIME_TO_EXPIRY, 0, 1.0f);
            input.set(BlackScholesVectorEngine.RISK_FREE_RATE, 0, 0.05f);
            input.set(BlackScholesVectorEngine.VOLATILITY, 0, 0.20f);
            input.set(BlackScholesVectorEngine.DIVIDEND_YIELD, 0, 0.0f);
            input.set(BlackScholesVectorEngine.IS_CALL, 0, 1.0f);
            assertThrows(IllegalArgumentException.class, () -> engine.price(input, output));
        }
    }
}
