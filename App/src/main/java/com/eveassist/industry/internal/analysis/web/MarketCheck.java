package com.eveassist.industry.internal.analysis.web;

import com.eveassist.industry.internal.analysis.application.AnalysisBreakdownV1;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.Duration;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Locale;

/**
 * The market part of an item's breakdown, across the row above its build (documentation/mockups/analysis-market-first.html,
 * the developer, 2026-12-04): its market figures as the page shows them, and a ladder of its prices on a log scale. Only
 * figures: nothing here is judged or coloured as good or bad.
 *
 * @param priceSetSecondsBefore how long before the order book was read the sell price was last set, or null when not known
 * @param outsidePercentOfJita the cheapest sell order elsewhere, in percent of the sale price
 * @param daysBelow the units elsewhere below Jita's price, in days of what the item trades
 * @param jitaTimesTraded the sale price over the traded average
 */
record MarketCheck(AnalysisBreakdownV1.Market market, BigDecimal salePrice, Long priceSetSecondsBefore,
                   BigDecimal outsidePercentOfJita, BigDecimal daysBelow, BigDecimal jitaTimesTraded, List<Mark> marks) {

    /** The ladder's width in its own units; the page scales it to the row, which the list keeps at least 64rem wide. */
    static final int WIDTH = 1000;
    private static final int EDGE = 16;
    /** Two label lanes above the line and two below, given out in price order so that neighbouring prices never share one. */
    private static final int[] LANES = {30, 66, 14, 82};
    /** Where the line the prices sit on is drawn. */
    private static final int LINE = 48;

    /**
     * A price on the ladder.
     *
     * @param kind {@code cost}, {@code traded}, {@code elsewhere} or {@code jita}: the label's message and the colour class
     * @param anchor where the label sits on its point: start and end keep labels near the edges inside the ladder
     */
    record Mark(String kind, String value, double x, int labelY, String anchor) {

        /** The theme colour of its kind of price, the same wherever the ladder is drawn. */
        public String colour() {
            return switch (kind) {
                case "traded" -> "text-success";
                case "elsewhere" -> "text-info";
                case "jita" -> "text-warning";
                default -> "opacity-70";
            };
        }

        /** Where the faint line from the label to the price ladder starts and ends. */
        public int leaderFrom() {
            return labelY < LINE ? labelY + 4 : LINE;
        }

        public int leaderTo() {
            return labelY < LINE ? LINE : labelY - 12;
        }
    }

    /** A price the item could be sold at, and its margin there; either is null when not known. */
    record MarginAt(String label, BigDecimal price, BigDecimal margin) {
    }

    /** The margin at Jita's price when the analysis ran, at the cheapest sell order elsewhere, and at the traded average. */
    public List<MarginAt> margins() {
        return List.of(new MarginAt("analysis.market.atJita", salePrice, market.marginAtSale()),
                new MarginAt("analysis.market.atElsewhere", market.outsideLowestSell(), market.marginAtOutsideLowest()),
                new MarginAt("analysis.market.atTraded", market.tradedAverage(), market.marginAtTradedAverage()));
    }

    /** Null for a breakdown stored before the market figures were kept. */
    static MarketCheck of(AnalysisBreakdownV1 breakdown) {
        var market = breakdown.market();
        if (market == null) {
            return null;
        }
        var sale = breakdown.salePrice();
        Long setBefore = market.sellPriceSetAt() == null || market.pricesAsOf() == null ? null
                : Math.max(0, Duration.between(market.sellPriceSetAt(), market.pricesAsOf()).toSeconds());
        var percentOfJita = ratio(market.outsideLowestSell(), sale, 100, 1);
        var days = market.outsideUnitsBelowSell() == null ? null
                : ratio(BigDecimal.valueOf(market.outsideUnitsBelowSell()), market.unitsPerDay(), 1, 2);
        var times = ratio(sale, market.tradedAverage(), 1, 1);
        return new MarketCheck(market, sale, setBefore, percentOfJita, days, times,
                marks(market.costPerUnit(), market.tradedAverage(), market.outsideLowestSell(), sale));
    }

    private static BigDecimal ratio(BigDecimal top, BigDecimal bottom, int times, int scale) {
        return top == null || bottom == null || bottom.signum() <= 0 ? null
                : top.multiply(BigDecimal.valueOf(times)).divide(bottom, scale, RoundingMode.HALF_UP);
    }

    private record Point(String kind, BigDecimal price) {
    }

    /** The prices that are known and more than 0, placed on a log scale with half a step of room at each end. */
    static List<Mark> marks(BigDecimal cost, BigDecimal traded, BigDecimal elsewhere, BigDecimal jita) {
        var points = new ArrayList<Point>();
        for (var point : List.of(new Point("cost", cost), new Point("traded", traded), new Point("elsewhere", elsewhere),
                new Point("jita", jita))) {
            if (point.price() != null && point.price().signum() > 0) {
                points.add(point);
            }
        }
        if (points.size() < 2) {
            return List.of();
        }
        points.sort(Comparator.comparing(Point::price));
        double low = Math.log10(points.getFirst().price().doubleValue() / 1.5);
        double high = Math.log10(points.getLast().price().doubleValue() * 1.5);
        var marks = new ArrayList<Mark>();
        for (int i = 0; i < points.size(); i++) {
            var point = points.get(i);
            double x = EDGE + (Math.log10(point.price().doubleValue()) - low) / (high - low) * (WIDTH - 2 * EDGE);
            x = Math.round(x * 10) / 10.0;
            var anchor = x < 70 ? "start" : x > WIDTH - 70 ? "end" : "middle";
            marks.add(new Mark(point.kind(), shortIsk(point.price()), x, LANES[i % LANES.length], anchor));
        }
        return marks;
    }

    /** An amount in a few characters: 92.6k, 6.87M, 1.20B. */
    static String shortIsk(BigDecimal amount) {
        double value = amount.doubleValue();
        if (value >= 1e9) {
            return String.format(Locale.ROOT, "%.2fB", value / 1e9);
        }
        if (value >= 1e6) {
            return String.format(Locale.ROOT, "%.2fM", value / 1e6);
        }
        if (value >= 1e3) {
            return String.format(Locale.ROOT, "%.1fk", value / 1e3);
        }
        return String.format(Locale.ROOT, "%,.2f", value);
    }
}
