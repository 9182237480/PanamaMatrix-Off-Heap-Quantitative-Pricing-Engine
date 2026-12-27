package com.panamamatrix.api;

import com.panamamatrix.api.ApiModels.BatchRequest;
import com.panamamatrix.api.ApiModels.DemoRequest;
import com.panamamatrix.api.ApiModels.OptionQuote;
import com.panamamatrix.api.ApiModels.PricedOption;
import com.panamamatrix.api.ApiModels.PricingResponse;
import com.panamamatrix.api.ApiModels.PricingRun;
import com.panamamatrix.math.BlackScholesVectorEngine;
import com.panamamatrix.memory.OffHeapFloatMatrix;

import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.UUID;

/** Adapts REST request data into the existing off-heap SIMD pricing engine. */
public final class PricingService {
    public static final int MAX_OPTIONS_PER_RUN = 100_000;
    private static final int SAMPLE_LIMIT = 32;

    @FunctionalInterface
    private interface OptionWriter {
        void write(OffHeapFloatMatrix inputs, int index);
    }

    private final BlackScholesVectorEngine engine = new BlackScholesVectorEngine();
    private final DatabaseRepository repository;

    public PricingService(DatabaseRepository repository) {
        this.repository = repository;
    }

    public PricingResponse priceDemo(DemoRequest request) {
        if (request == null) {
            throw new IllegalArgumentException("Request body is required");
        }
        validateCount(request.optionCount());
        String type = normalizeType(request.type());
        return execute(request.optionCount(), (inputs, index) -> {
            float spotScale = 0.90f + (index % 201) * 0.001f;
            float strikeScale = 0.95f + (index % 101) * 0.001f;
            float expiryScale = 0.85f + (index % 5) * 0.075f;
            float volatilityScale = 0.90f + (index % 5) * 0.05f;
            writeOption(inputs, index,
                    request.spot() * spotScale,
                    request.strike() * strikeScale,
                    request.timeToExpiry() * expiryScale,
                    request.riskFreeRate(),
                    request.volatility() * volatilityScale,
                    request.dividendYield(), type);
        });
    }

    public PricingResponse priceBatch(BatchRequest request) {
        if (request == null || request.options() == null) {
            throw new IllegalArgumentException("Request must include an options array");
        }
        validateCount(request.options().size());
        List<OptionQuote> options = request.options();
        for (int i = 0; i < options.size(); i++) {
            if (options.get(i) == null) {
                throw new IllegalArgumentException("Option at index " + i + " is null");
            }
            normalizeType(options.get(i).type());
        }
        return execute(options.size(), (inputs, index) -> {
            OptionQuote option = options.get(index);
            writeOption(inputs, index, option.spot(), option.strike(), option.timeToExpiry(),
                    option.riskFreeRate(), option.volatility(), option.dividendYield(), normalizeType(option.type()));
        });
    }

    private PricingResponse execute(int count, OptionWriter optionWriter) {
        try (OffHeapFloatMatrix inputs = new OffHeapFloatMatrix(BlackScholesVectorEngine.INPUT_ROWS, count);
             OffHeapFloatMatrix outputs = new OffHeapFloatMatrix(BlackScholesVectorEngine.OUTPUT_ROWS, count)) {
            for (int i = 0; i < count; i++) {
                optionWriter.write(inputs, i);
            }

            long start = System.nanoTime();
            engine.price(inputs, outputs);
            long elapsedNanos = System.nanoTime() - start;

            double priceTotal = 0.0;
            double deltaTotal = 0.0;
            double gammaTotal = 0.0;
            List<PricedOption> sample = new ArrayList<>(Math.min(count, SAMPLE_LIMIT));
            for (int i = 0; i < count; i++) {
                float price = outputs.get(BlackScholesVectorEngine.PRICE, i);
                float delta = outputs.get(BlackScholesVectorEngine.DELTA, i);
                float gamma = outputs.get(BlackScholesVectorEngine.GAMMA, i);
                priceTotal += price;
                deltaTotal += delta;
                gammaTotal += gamma;
                if (i < SAMPLE_LIMIT) {
                    sample.add(new PricedOption(i, inputs.get(BlackScholesVectorEngine.IS_CALL, i) == 1.0f
                            ? "CALL" : "PUT", price, delta, gamma));
                }
            }

            PricingRun run = new PricingRun(UUID.randomUUID().toString(), Instant.now().toString(), count,
                    elapsedNanos, priceTotal / count, deltaTotal / count, gammaTotal / count);
            repository.save(run);
            return new PricingResponse(run, List.copyOf(sample));
        }
    }

    private static void writeOption(OffHeapFloatMatrix inputs, int index, float spot, float strike,
                                    float timeToExpiry, float riskFreeRate, float volatility,
                                    float dividendYield, String type) {
        inputs.set(BlackScholesVectorEngine.SPOT, index, spot);
        inputs.set(BlackScholesVectorEngine.STRIKE, index, strike);
        inputs.set(BlackScholesVectorEngine.TIME_TO_EXPIRY, index, timeToExpiry);
        inputs.set(BlackScholesVectorEngine.RISK_FREE_RATE, index, riskFreeRate);
        inputs.set(BlackScholesVectorEngine.VOLATILITY, index, volatility);
        inputs.set(BlackScholesVectorEngine.DIVIDEND_YIELD, index, dividendYield);
        inputs.set(BlackScholesVectorEngine.IS_CALL, index, "CALL".equals(type) ? 1.0f : 0.0f);
    }

    private static void validateCount(int count) {
        if (count < 1 || count > MAX_OPTIONS_PER_RUN) {
            throw new IllegalArgumentException("Option count must be between 1 and " + MAX_OPTIONS_PER_RUN);
        }
    }

    private static String normalizeType(String type) {
        if (type == null) {
            throw new IllegalArgumentException("Option type must be CALL or PUT");
        }
        String normalized = type.toUpperCase(Locale.ROOT);
        if (!normalized.equals("CALL") && !normalized.equals("PUT")) {
            throw new IllegalArgumentException("Option type must be CALL or PUT");
        }
        return normalized;
    }
}
