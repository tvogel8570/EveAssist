package com.eveassist.planetary.internal.domain;

import java.math.BigDecimal;
import java.math.MathContext;
import java.util.List;
import java.util.function.UnaryOperator;
import org.jmolecules.ddd.annotation.ValueObject;

/**
 * Where a product's net value has been going over the last days, measured two ways.
 *
 * @param changePercent the last {@value #WINDOW_DAYS} days against the {@value #WINDOW_DAYS} before them, or null when
 *        either had no trade or the earlier left nothing above 0
 * @param slopePercent how far a straight line through the last {@value #WINDOW_DAYS} days moves from their first day to
 *        their last, as a part of their mean, or null with fewer than two traded days or a mean not above 0
 */
@ValueObject
public record Trend(BigDecimal changePercent, BigDecimal slopePercent) {

    public static final int WINDOW_DAYS = 30;

    /** A day with a trade: how long before the latest day, the average price and the units. */
    public record Day(int daysBack, BigDecimal price, long volume) {
    }

    /** @param net what a price leaves, for each P1 unit */
    public static Trend of(List<Day> days, UnaryOperator<BigDecimal> net) {
        var recent = days.stream().filter(day -> day.daysBack() < WINDOW_DAYS).toList();
        var earlier = days.stream()
                .filter(day -> day.daysBack() >= WINDOW_DAYS && day.daysBack() < 2 * WINDOW_DAYS).toList();
        return new Trend(change(recent, earlier, net), slope(recent, net));
    }

    private static BigDecimal change(List<Day> recent, List<Day> earlier, UnaryOperator<BigDecimal> net) {
        if (recent.isEmpty() || earlier.isEmpty()) {
            return null;
        }
        var before = net.apply(weightedPrice(earlier));
        if (before.signum() <= 0) {
            return null;
        }
        return net.apply(weightedPrice(recent)).subtract(before).movePointRight(2)
                .divide(before, MathContext.DECIMAL64);
    }

    private static BigDecimal weightedPrice(List<Day> days) {
        var worth = BigDecimal.ZERO;
        var units = BigDecimal.ZERO;
        for (var day : days) {
            var volume = BigDecimal.valueOf(day.volume());
            worth = worth.add(day.price().multiply(volume));
            units = units.add(volume);
        }
        return worth.divide(units, MathContext.DECIMAL64);
    }

    /** Least squares, each traded day counting once, placed where it falls in time. */
    private static BigDecimal slope(List<Day> days, UnaryOperator<BigDecimal> net) {
        if (days.size() < 2) {
            return null;
        }
        var count = BigDecimal.valueOf(days.size());
        var values = days.stream().map(day -> net.apply(day.price())).toList();
        var meanValue = values.stream().reduce(BigDecimal.ZERO, BigDecimal::add).divide(count, MathContext.DECIMAL64);
        if (meanValue.signum() <= 0) {
            return null;
        }
        var meanBack = BigDecimal.valueOf(days.stream().mapToInt(Day::daysBack).sum())
                .divide(count, MathContext.DECIMAL64);
        var together = BigDecimal.ZERO;
        var spread = BigDecimal.ZERO;
        for (int i = 0; i < days.size(); i++) {
            // later days are further along the line, and they are fewer days back
            var along = meanBack.subtract(BigDecimal.valueOf(days.get(i).daysBack()));
            together = together.add(along.multiply(values.get(i).subtract(meanValue)));
            spread = spread.add(along.pow(2));
        }
        if (spread.signum() == 0) {
            return null;
        }
        return together.multiply(BigDecimal.valueOf((WINDOW_DAYS - 1) * 100L))
                .divide(spread.multiply(meanValue), MathContext.DECIMAL64);
    }
}
