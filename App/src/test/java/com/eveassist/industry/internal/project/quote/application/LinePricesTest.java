package com.eveassist.industry.internal.project.quote.application;

import static org.assertj.core.api.Assertions.assertThat;

import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.List;
import java.util.Random;
import org.junit.jupiter.api.Test;

/** How a quote's total is shared out as a price for each line. Every case is worked out by hand from the rule the developer chose on 2026-11-25. */
class LinePricesTest {

    private static LinePrices.Product product(String name, long quantity, String price) {
        return new LinePrices.Product(name, quantity, price == null ? null : new BigDecimal(price));
    }

    private static List<String> units(LinePrices.Result result) {
        return result.lines().stream().map(line -> line.unitPrice().toPlainString()).toList();
    }

    @Test
    void theTotalIsSharedByMarketValueSoDifferentShipsGetDifferentPrices() {
        // a Vexor worth 4M and 2 Legions worth 6M each: the values are 4M and 12M, a quarter and three quarters of 16M
        var result = LinePrices.of(new BigDecimal("16000000"), List.of(product("Vexor", 1, "4000000"), product("Legion", 2, "6000000")));

        assertThat(units(result)).containsExactly("4000000.00", "6000000.00");
        isMoney(result.total(), "16000000");
        assertThat(result.evenly()).isFalse();
    }

    @Test
    void aProductWithNoPriceMakesEveryUnitPricedAlikeAndSaysSo() {
        var result = LinePrices.of(new BigDecimal("15000000"), List.of(product("Vexor", 1, null), product("Legion", 2, "6000000")));

        assertThat(units(result)).containsExactly("5000000.00", "5000000.00");
        assertThat(result.evenly()).isTrue();
        // a price of 0 is no price
        assertThat(LinePrices.of(new BigDecimal("1000"), List.of(product("A", 1, "0"), product("B", 1, "5"))).evenly()).isTrue();
    }

    @Test
    void noProductsGiveNoLines() {
        assertThat(LinePrices.of(new BigDecimal("1000"), List.of()).lines()).isEmpty();
    }

    private static void isMoney(BigDecimal actual, String expected) {
        assertThat(actual).isEqualByComparingTo(expected);
        assertThat(actual.scale()).isEqualTo(2);
    }

    @Test
    void aNewQuotesUnitPriceHasCentsAndEveryRowAddsUp() {
        var result = LinePrices.of(new BigDecimal("4401000"), List.of(product("Ammo", 1_000_000, null)));

        var line = result.lines().getFirst();
        isMoney(line.unitPrice(), "4.41");
        isMoney(line.extension(), "4410000");
        isMoney(result.total(), "4410000");
    }

    @Test
    void aNewQuotesUnitPriceIsRoundedUpSoNothingIsGivenAwayAndNoPriceIsNothing() {
        var thirds = LinePrices.of(new BigDecimal("10000"), List.of(product("A", 3, "5")));
        isMoney(thirds.lines().getFirst().unitPrice(), "3333.34");
        isMoney(thirds.total(), "10000.02");

        var tiny = LinePrices.of(new BigDecimal("400"), List.of(product("Ammo", 1_000_000, "5")));
        isMoney(tiny.lines().getFirst().unitPrice(), "0.01");
        isMoney(tiny.total(), "10000");
    }

    @Test
    void whateverTheNumbersANewQuotesRowsAddUpAndTheTotalIsAtMostACentAUnitAboveWhatWasShared() {
        var random = new Random(29_11_2026);
        for (int round = 0; round < 500; round++) {
            var products = new ArrayList<LinePrices.Product>();
            long units = 0;
            for (int i = 0, count = 1 + random.nextInt(5); i < count; i++) {
                var quantity = 1 + random.nextInt(100_000);
                units += quantity;
                products.add(product("P" + i, quantity, random.nextInt(10) == 0 ? null : String.valueOf(1 + random.nextInt(2_000_000_000))));
            }
            var total = new BigDecimal(random.nextInt(2_000_000_000)).add(BigDecimal.valueOf(random.nextInt(100), 2));

            var result = LinePrices.of(total, products);

            var sum = BigDecimal.ZERO;
            for (var line : result.lines()) {
                assertThat(line.extension()).isEqualByComparingTo(line.unitPrice().multiply(BigDecimal.valueOf(line.quantity())));
                sum = sum.add(line.extension());
            }
            assertThat(result.total()).as("round %s", round).isEqualByComparingTo(sum)
                    .isGreaterThanOrEqualTo(total).isLessThanOrEqualTo(total.add(BigDecimal.valueOf(units, 2)));
        }
    }
}
