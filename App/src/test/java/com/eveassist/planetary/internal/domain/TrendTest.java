package com.eveassist.planetary.internal.domain;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.within;

import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.List;
import java.util.function.UnaryOperator;
import org.junit.jupiter.api.Test;

class TrendTest {

    private static final UnaryOperator<BigDecimal> AS_IS = price -> price;

    private static Trend.Day day(int daysBack, long price, long volume) {
        return new Trend.Day(daysBack, BigDecimal.valueOf(price), volume);
    }

    @Test
    void comparesTheLastThirtyDaysWithTheThirtyBeforeByVolume() {
        var trend = Trend.of(List.of(day(60, 1, 1), day(59, 100, 1), day(30, 200, 3), day(29, 210, 1), day(0, 210, 1)),
                AS_IS);

        // 175 before (day 60 is outside), 210 now
        assertThat(trend.changePercent().doubleValue()).isCloseTo(20, within(0.0001));
    }

    @Test
    void followsAStraightLineOverTheLastThirtyDays() {
        var days = new ArrayList<Trend.Day>();
        for (int back = 29; back >= 0; back--) {
            days.add(day(back, 100 + (29 - back), 1));
        }

        // rises 29 over the window, around a mean of 114.5
        assertThat(Trend.of(days, AS_IS).slopePercent().doubleValue()).isCloseTo(2900 / 114.5, within(0.0001));
        // the value left is what is measured, not the price
        assertThat(Trend.of(days, price -> price.subtract(BigDecimal.valueOf(50))).slopePercent().doubleValue())
                .isCloseTo(2900 / 64.5, within(0.0001));
    }

    @Test
    void saysNothingWithoutEnoughToGoBy() {
        assertThat(Trend.of(List.of(), AS_IS)).isEqualTo(new Trend(null, null));
        assertThat(Trend.of(List.of(day(0, 100, 1)), AS_IS)).isEqualTo(new Trend(null, null));
        assertThat(Trend.of(List.of(day(40, 100, 1), day(1, 100, 1), day(0, 100, 1)), price -> BigDecimal.ZERO))
                .isEqualTo(new Trend(null, null));
    }
}
