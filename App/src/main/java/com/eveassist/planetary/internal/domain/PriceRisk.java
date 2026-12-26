package com.eveassist.planetary.internal.domain;

import java.math.BigDecimal;
import java.math.MathContext;
import org.jmolecules.ddd.annotation.ValueObject;

/**
 * How far a product's net value may move between choosing a colony and selling what it makes. All in percent.
 *
 * @param worstPercent the worst month against the mean, so 0 or below
 * @param swingPercent the standard deviation of the months as a part of the mean
 * @param changePercent see {@link Trend}; null when there is nothing to go by
 * @param slopePercent see {@link Trend}; null when there is nothing to go by
 */
@ValueObject
public record PriceRisk(BigDecimal worstPercent, BigDecimal swingPercent, BigDecimal changePercent,
        BigDecimal slopePercent) {

    private static final BigDecimal FALLING = BigDecimal.valueOf(-10);
    private static final BigDecimal JUMPY = BigDecimal.valueOf(8);

    /** @param months of a product whose mean is above 0 */
    public static PriceRisk of(Steadiness months, Trend trend) {
        var worst = months.worst().subtract(months.mean()).movePointRight(2)
                .divide(months.mean(), MathContext.DECIMAL64);
        return new PriceRisk(worst, months.swingPercent(), trend.changePercent(), trend.slopePercent());
    }

    /** Either 30 day figure is down by a tenth or more. */
    public boolean falling() {
        return atOrBelow(changePercent) || atOrBelow(slopePercent);
    }

    /** The months swing by 8% or more. */
    public boolean jumpy() {
        return jumpy(swingPercent);
    }

    /** The same mark, for choosing what to make before its other figures are worked out. */
    public static boolean jumpy(BigDecimal swingPercent) {
        return swingPercent != null && swingPercent.compareTo(JUMPY) >= 0;
    }

    private static boolean atOrBelow(BigDecimal percent) {
        return percent != null && percent.compareTo(FALLING) <= 0;
    }
}
