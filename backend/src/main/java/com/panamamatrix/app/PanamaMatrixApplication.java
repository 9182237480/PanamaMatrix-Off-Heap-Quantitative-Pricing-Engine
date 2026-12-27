package com.panamamatrix.app;

import com.panamamatrix.math.BlackScholesVectorEngine;
import com.panamamatrix.memory.OffHeapFloatMatrix;

/** Small, reproducible 100,000-option demonstration of the off-heap SIMD pricing path. */
public final class PanamaMatrixApplication {
    private static final int DEFAULT_OPTION_COUNT = 100_000;

    private PanamaMatrixApplication() {
    }

    public static void main(String[] args) {
        int optionCount = args.length == 0 ? DEFAULT_OPTION_COUNT : Integer.parseInt(args[0]);
        if (optionCount <= 0) {
            throw new IllegalArgumentException("Option count must be positive");
        }

        try (OffHeapFloatMatrix inputs = new OffHeapFloatMatrix(BlackScholesVectorEngine.INPUT_ROWS, optionCount);
             OffHeapFloatMatrix outputs = new OffHeapFloatMatrix(BlackScholesVectorEngine.OUTPUT_ROWS, optionCount)) {
            populateSamplePortfolio(inputs);
            long start = System.nanoTime();
            new BlackScholesVectorEngine().price(inputs, outputs);
            long elapsedNanos = System.nanoTime() - start;

            System.out.printf("Priced %,d European options in %.3f ms (%.0f options/s)%n",
                    optionCount, elapsedNanos / 1_000_000.0,
                    optionCount * 1_000_000_000.0 / elapsedNanos);
            System.out.println("First option: price=" + outputs.get(BlackScholesVectorEngine.PRICE, 0)
                    + ", delta=" + outputs.get(BlackScholesVectorEngine.DELTA, 0)
                    + ", gamma=" + outputs.get(BlackScholesVectorEngine.GAMMA, 0));
            System.out.printf("Native matrices: %.2f MiB%n",
                    (inputs.byteSize() + outputs.byteSize()) / (1024.0 * 1024.0));
        }
    }

    private static void populateSamplePortfolio(OffHeapFloatMatrix inputs) {
        for (int i = 0; i < inputs.columns(); i++) {
            float spot = 80.0f + (i % 400) * 0.1f;
            float strike = 90.0f + (i % 300) * 0.1f;
            inputs.set(BlackScholesVectorEngine.SPOT, i, spot);
            inputs.set(BlackScholesVectorEngine.STRIKE, i, strike);
            inputs.set(BlackScholesVectorEngine.TIME_TO_EXPIRY, i, 0.25f + (i % 8) * 0.25f);
            inputs.set(BlackScholesVectorEngine.RISK_FREE_RATE, i, 0.02f);
            inputs.set(BlackScholesVectorEngine.VOLATILITY, i, 0.15f + (i % 5) * 0.025f);
            inputs.set(BlackScholesVectorEngine.DIVIDEND_YIELD, i, 0.01f);
            inputs.set(BlackScholesVectorEngine.IS_CALL, i, (i & 1) == 0 ? 1.0f : 0.0f);
        }
    }
}
