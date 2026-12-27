package com.panamamatrix.math;

import com.panamamatrix.memory.OffHeapFloatMatrix;
import jdk.incubator.vector.FloatVector;
import jdk.incubator.vector.VectorMask;
import jdk.incubator.vector.VectorOperators;
import jdk.incubator.vector.VectorSpecies;

import java.lang.foreign.MemorySegment;
import java.nio.ByteOrder;

/** 256-bit SIMD Black-Scholes pricing and first-/second-order spot Greeks. */
public final class BlackScholesVectorEngine {
    public static final int SPOT = 0;
    public static final int STRIKE = 1;
    public static final int TIME_TO_EXPIRY = 2;
    public static final int RISK_FREE_RATE = 3;
    public static final int VOLATILITY = 4;
    public static final int DIVIDEND_YIELD = 5;
    public static final int IS_CALL = 6;
    public static final int INPUT_ROWS = 7;

    public static final int PRICE = 0;
    public static final int DELTA = 1;
    public static final int GAMMA = 2;
    public static final int OUTPUT_ROWS = 3;

    private static final VectorSpecies<Float> SPECIES = FloatVector.SPECIES_256;
    private static final float INV_SQRT_TWO_PI = 0.3989422804f;
    private static final float B1 = 0.319381530f;
    private static final float B2 = -0.356563782f;
    private static final float B3 = 1.781477937f;
    private static final float B4 = -1.821255978f;
    private static final float B5 = 1.330274429f;

    public void price(OffHeapFloatMatrix inputs, OffHeapFloatMatrix outputs) {
        if (inputs.rows() != INPUT_ROWS) {
            throw new IllegalArgumentException("Input matrix must have 7 feature rows");
        }
        if (outputs.rows() != OUTPUT_ROWS || outputs.columns() != inputs.columns()) {
            throw new IllegalArgumentException("Output matrix must have 3 rows and match the option count");
        }
        if (inputs == outputs) {
            throw new IllegalArgumentException("Input and output matrices must be distinct");
        }
        validateInputs(inputs);

        int count = inputs.columns();
        MemorySegment source = inputs.segment();
        MemorySegment destination = outputs.segment();
        for (int index = 0; index < count; index += SPECIES.length()) {
            VectorMask<Float> mask = SPECIES.indexInRange(index, count);
            FloatVector spot = load(source, SPOT, index, count, mask);
            FloatVector strike = load(source, STRIKE, index, count, mask);
            FloatVector time = load(source, TIME_TO_EXPIRY, index, count, mask);
            FloatVector rate = load(source, RISK_FREE_RATE, index, count, mask);
            FloatVector volatility = load(source, VOLATILITY, index, count, mask);
            FloatVector dividend = load(source, DIVIDEND_YIELD, index, count, mask);
            FloatVector callFlag = load(source, IS_CALL, index, count, mask);

            FloatVector sqrtTime = time.sqrt();
            FloatVector sigmaSqrtTime = volatility.mul(sqrtTime);
            FloatVector logMoneyness = spot.lanewise(VectorOperators.LOG)
                    .sub(strike.lanewise(VectorOperators.LOG));
            FloatVector varianceTerm = rate.sub(dividend)
                    .add(volatility.mul(volatility).mul(0.5f)).mul(time);
            FloatVector d1 = logMoneyness.add(varianceTerm).div(sigmaSqrtTime);
            FloatVector d2 = d1.sub(sigmaSqrtTime);

            FloatVector dividendDiscount = dividend.mul(time).neg().lanewise(VectorOperators.EXP);
            FloatVector rateDiscount = rate.mul(time).neg().lanewise(VectorOperators.EXP);
            FloatVector discountedSpot = spot.mul(dividendDiscount);
            FloatVector discountedStrike = strike.mul(rateDiscount);
            FloatVector cdfD1 = normalCdf(d1);
            FloatVector cdfD2 = normalCdf(d2);
            FloatVector callPrice = discountedSpot.mul(cdfD1).sub(discountedStrike.mul(cdfD2));
            FloatVector putPrice = discountedStrike.mul(normalCdf(d2.neg()))
                    .sub(discountedSpot.mul(normalCdf(d1.neg())));
            VectorMask<Float> putMask = callFlag.eq(0.0f);
            FloatVector price = callPrice.blend(putPrice, putMask);

            FloatVector callDelta = dividendDiscount.mul(cdfD1);
            FloatVector putDelta = dividendDiscount.mul(cdfD1.sub(1.0f));
            FloatVector delta = callDelta.blend(putDelta, putMask);
            FloatVector density = d1.mul(d1).mul(-0.5f).lanewise(VectorOperators.EXP)
                    .mul(INV_SQRT_TWO_PI);
            FloatVector gamma = dividendDiscount.mul(density).div(spot.mul(sigmaSqrtTime));

            store(destination, PRICE, index, count, price, mask);
            store(destination, DELTA, index, count, delta, mask);
            store(destination, GAMMA, index, count, gamma, mask);
        }
    }

    private static FloatVector load(MemorySegment segment, int row, int index, int columns,
                                    VectorMask<Float> mask) {
        long offset = ((long) row * columns + index) * Float.BYTES;
        return FloatVector.fromMemorySegment(SPECIES, segment, offset, ByteOrder.nativeOrder(), mask);
    }

    private static void store(MemorySegment segment, int row, int index, int columns,
                              FloatVector values, VectorMask<Float> mask) {
        long offset = ((long) row * columns + index) * Float.BYTES;
        values.intoMemorySegment(segment, offset, ByteOrder.nativeOrder(), mask);
    }

    private static FloatVector normalCdf(FloatVector value) {
        FloatVector absolute = value.abs();
        FloatVector t = FloatVector.broadcast(SPECIES, 1.0f)
                .div(absolute.mul(0.2316419f).add(1.0f));
        FloatVector polynomial = t.mul(B5).add(B4).mul(t).add(B3)
                .mul(t).add(B2).mul(t).add(B1).mul(t);
        FloatVector tail = absolute.mul(absolute).mul(-0.5f)
                .lanewise(VectorOperators.EXP).mul(INV_SQRT_TWO_PI).mul(polynomial);
        FloatVector positiveCdf = FloatVector.broadcast(SPECIES, 1.0f).sub(tail);
        return positiveCdf.blend(FloatVector.broadcast(SPECIES, 1.0f).sub(positiveCdf), value.lt(0.0f));
    }

    private static void validateInputs(OffHeapFloatMatrix inputs) {
        for (int i = 0; i < inputs.columns(); i++) {
            float spot = inputs.get(SPOT, i);
            float strike = inputs.get(STRIKE, i);
            float time = inputs.get(TIME_TO_EXPIRY, i);
            float rate = inputs.get(RISK_FREE_RATE, i);
            float volatility = inputs.get(VOLATILITY, i);
            float dividend = inputs.get(DIVIDEND_YIELD, i);
            float callFlag = inputs.get(IS_CALL, i);
            if (!Float.isFinite(spot) || !Float.isFinite(strike) || !Float.isFinite(time)
                    || !Float.isFinite(rate) || !Float.isFinite(volatility)
                    || !Float.isFinite(dividend) || spot <= 0.0f || strike <= 0.0f
                    || time <= 0.0f || volatility <= 0.0f
                    || (callFlag != 0.0f && callFlag != 1.0f)) {
                throw new IllegalArgumentException("Invalid option inputs at column " + i);
            }
            if (Math.abs(rate * time) > 80.0f || Math.abs(dividend * time) > 80.0f) {
                throw new IllegalArgumentException("Rate multiplied by expiry must be within [-80, 80] at column " + i);
            }
        }
    }
}
