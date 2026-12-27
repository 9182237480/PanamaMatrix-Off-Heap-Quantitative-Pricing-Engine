package com.panamamatrix.math;

/** Scalar double-precision Black-Scholes implementation used as a correctness reference. */
public final class BlackScholesReference {
    private static final double INV_SQRT_TWO_PI = 0.3989422804014327;
    private static final double B1 = 0.319381530;
    private static final double B2 = -0.356563782;
    private static final double B3 = 1.781477937;
    private static final double B4 = -1.821255978;
    private static final double B5 = 1.330274429;

    private BlackScholesReference() {
    }

    public record Result(double price, double delta, double gamma) {
    }

    public static Result price(float spot, float strike, float timeToExpiry, float riskFreeRate,
                              float volatility, float dividendYield, boolean call) {
        if (!(spot > 0.0f) || !(strike > 0.0f) || !(timeToExpiry > 0.0f)
                || !(volatility > 0.0f)
                || !Float.isFinite(spot) || !Float.isFinite(strike)
                || !Float.isFinite(timeToExpiry) || !Float.isFinite(riskFreeRate)
                || !Float.isFinite(volatility) || !Float.isFinite(dividendYield)) {
            throw new IllegalArgumentException("Option inputs must be finite; spot, strike, time and volatility must be positive");
        }

        double s = spot;
        double k = strike;
        double t = timeToExpiry;
        double r = riskFreeRate;
        double sigma = volatility;
        double q = dividendYield;
        double sqrtT = Math.sqrt(t);
        double sigmaSqrtT = sigma * sqrtT;
        double d1 = (Math.log(s / k) + (r - q + 0.5 * sigma * sigma) * t) / sigmaSqrtT;
        double d2 = d1 - sigmaSqrtT;
        double discountedSpot = s * Math.exp(-q * t);
        double discountedStrike = k * Math.exp(-r * t);
        double cdf1 = normalCdf(d1);
        double cdf2 = normalCdf(d2);
        double price = call
                ? discountedSpot * cdf1 - discountedStrike * cdf2
                : discountedStrike * normalCdf(-d2) - discountedSpot * normalCdf(-d1);
        double delta = call ? Math.exp(-q * t) * cdf1 : Math.exp(-q * t) * (cdf1 - 1.0);
        double gamma = Math.exp(-q * t) * INV_SQRT_TWO_PI * Math.exp(-0.5 * d1 * d1)
                / (s * sigmaSqrtT);
        return new Result(price, delta, gamma);
    }

    private static double normalCdf(double x) {
        double absolute = Math.abs(x);
        double t = 1.0 / (1.0 + 0.2316419 * absolute);
        double polynomial = (((((B5 * t + B4) * t + B3) * t + B2) * t + B1) * t);
        double positiveCdf = 1.0 - INV_SQRT_TWO_PI * Math.exp(-0.5 * absolute * absolute) * polynomial;
        return x < 0.0 ? 1.0 - positiveCdf : positiveCdf;
    }
}
