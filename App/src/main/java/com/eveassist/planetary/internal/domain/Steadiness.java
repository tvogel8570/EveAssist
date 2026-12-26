package com.eveassist.planetary.internal.domain;

import java.math.BigDecimal;
import java.math.MathContext;
import java.util.List;
import java.util.Optional;
import org.jmolecules.ddd.annotation.ValueObject;

/**
 * How a monthly figure behaved.
 *
 * @param swingPercent the standard deviation as a part of the mean, or null when the mean is not above 0
 */
@ValueObject
public record Steadiness(BigDecimal mean, BigDecimal worst, BigDecimal best, BigDecimal swingPercent, int months) {

    /** Empty when there is no month to go by. */
    public static Optional<Steadiness> of(List<BigDecimal> monthly) {
        if (monthly.isEmpty()) {
            return Optional.empty();
        }
        var count = BigDecimal.valueOf(monthly.size());
        var mean = monthly.stream().reduce(BigDecimal.ZERO, BigDecimal::add).divide(count, MathContext.DECIMAL64);
        BigDecimal swing = null;
        if (mean.signum() > 0) {
            var variance = monthly.stream().map(value -> value.subtract(mean).pow(2))
                    .reduce(BigDecimal.ZERO, BigDecimal::add).divide(count, MathContext.DECIMAL64);
            swing = variance.sqrt(MathContext.DECIMAL64).movePointRight(2).divide(mean, MathContext.DECIMAL64);
        }
        return Optional.of(new Steadiness(mean, monthly.stream().min(BigDecimal::compareTo).orElseThrow(),
                monthly.stream().max(BigDecimal::compareTo).orElseThrow(), swing, monthly.size()));
    }
}
