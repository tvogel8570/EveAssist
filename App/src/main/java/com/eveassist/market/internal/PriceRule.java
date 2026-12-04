package com.eveassist.market.internal;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Optional;

/**
 * The price rule from the requirements: the volume-weighted average of the best orders that make up a share of one
 * side's volume (the cheapest sell orders, or the highest buy orders). The same price is used whatever the quantity.
 */
final class PriceRule {

    /** The default share. It becomes a user setting later. */
    static final BigDecimal DEFAULT_SHARE = new BigDecimal("0.05");

    /** @param issued when the order was placed or its price last changed, or null where that is not known */
    record BookOrder(BigDecimal price, long volume, Instant issued) {

        BookOrder(BigDecimal price, long volume) {
            this(price, volume, null);
        }
    }

    /** An order the rule takes units from, and how many. */
    record Taken(BookOrder order, BigDecimal units) {
    }

    private PriceRule() {
    }

    /** Empty when the side has no volume. A share of 1 gives the average of the whole side. */
    static Optional<BigDecimal> price(List<BookOrder> side, boolean highestFirst, BigDecimal share) {
        var taken = taken(side, highestFirst, share);
        if (taken.isEmpty()) {
            return Optional.empty();
        }
        var units = BigDecimal.ZERO;
        var worth = BigDecimal.ZERO;
        for (var part : taken) {
            units = units.add(part.units());
            worth = worth.add(part.order().price().multiply(part.units()));
        }
        return Optional.of(worth.divide(units, 2, RoundingMode.HALF_UP));
    }

    /** The orders the price is worked out from, best first, and the units taken from each. None when the side has no volume. */
    static List<Taken> taken(List<BookOrder> side, boolean highestFirst, BigDecimal share) {
        var total = side.stream().mapToLong(BookOrder::volume).sum();
        if (total <= 0) {
            return List.of();
        }
        var target = BigDecimal.valueOf(total).multiply(share);
        var best = side.stream()
                .sorted(highestFirst
                        ? Comparator.comparing(BookOrder::price).reversed()
                        : Comparator.comparing(BookOrder::price))
                .toList();
        var result = new ArrayList<Taken>();
        var units = BigDecimal.ZERO;
        for (var order : best) {
            var wanted = target.subtract(units);
            if (wanted.signum() <= 0) {
                break;
            }
            var part = wanted.min(BigDecimal.valueOf(order.volume()));
            units = units.add(part);
            result.add(new Taken(order, part));
        }
        return result;
    }
}
