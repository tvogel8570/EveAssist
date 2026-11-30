package com.eveassist.industry.internal.project.quote.application;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.util.ArrayList;
import java.util.List;

/**
 * Shares a quote's total out as a price for each of its lines (decided with the developer on 2026-11-25), because the quote is one total and the sheet a
 * buyer gets has a unit price and an extension for each product. The shares follow the products' market value (the Jita price at the project's price basis times
 * the quantity), since the app has no cost for a single product: parts are shared between them. If any product has no price, every unit gets the same price instead.
 *
 * <p>A unit price is ISK with cents, rounded <em>up</em>, and an extension is the quantity times it, so every row adds up. The quote's total is the sum of the
 * extensions, which can be a little above the total that was shared, by less than a cent for each unit (the developer, 2026-11-29).
 */
final class LinePrices {

    /** A product of the quote with its quantity and its market price per unit (null when it has none). */
    record Product(String name, long quantity, BigDecimal marketPrice) {
    }

    /** The lines, whether they had to be priced alike because a product had no market price, and the quote's total. */
    record Result(List<QuoteFacts.Line> lines, boolean evenly, BigDecimal total) {
    }

    private LinePrices() {
    }

    static Result of(BigDecimal total, List<Product> products) {
        var lines = new ArrayList<QuoteFacts.Line>();
        var sum = BigDecimal.ZERO.setScale(2);
        var weights = weights(products);
        var weightSum = weights.stream().reduce(BigDecimal.ZERO, BigDecimal::add);
        for (int i = 0; i < products.size(); i++) {
            var quantity = BigDecimal.valueOf(products.get(i).quantity());
            var unit = total.multiply(weights.get(i)).divide(weightSum.multiply(quantity), 2, RoundingMode.CEILING);
            var line = line(products.get(i).name(), products.get(i).quantity(), unit);
            lines.add(line);
            sum = sum.add(line.extension());
        }
        return new Result(lines, !priced(products), sum);
    }

    static QuoteFacts.Line line(String name, long quantity, BigDecimal unitPrice) {
        return new QuoteFacts.Line(name, quantity, unitPrice, unitPrice.multiply(BigDecimal.valueOf(quantity)));
    }

    private static boolean priced(List<Product> products) {
        return products.stream().allMatch(product -> product.marketPrice() != null && product.marketPrice().signum() > 0);
    }

    private static List<BigDecimal> weights(List<Product> products) {
        var priced = priced(products);
        return products.stream()
                .map(product -> BigDecimal.valueOf(product.quantity()).multiply(priced ? product.marketPrice() : BigDecimal.ONE)).toList();
    }
}
