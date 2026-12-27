package com.panamamatrix.api;

import java.util.List;

/** JSON request and response records shared by the local REST API. */
public final class ApiModels {
    private ApiModels() {
    }

    public record OptionQuote(
            float spot,
            float strike,
            float timeToExpiry,
            float riskFreeRate,
            float volatility,
            float dividendYield,
            String type) {
    }

    public record BatchRequest(List<OptionQuote> options) {
    }

    public record DemoRequest(
            int optionCount,
            float spot,
            float strike,
            float timeToExpiry,
            float riskFreeRate,
            float volatility,
            float dividendYield,
            String type) {
    }

    public record PricingRun(
            String id,
            String createdAt,
            int optionCount,
            long elapsedNanos,
            double averagePrice,
            double averageDelta,
            double averageGamma) {
    }

    public record PricedOption(
            int index,
            String type,
            float price,
            float delta,
            float gamma) {
    }

    public record PricingResponse(PricingRun run, List<PricedOption> sample) {
    }

    public record HealthResponse(String status, String database, String vectorWidth) {
    }

    public record ErrorResponse(String error) {
    }
}
