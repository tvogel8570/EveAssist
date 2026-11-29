package com.eveassist.market;

import static org.assertj.core.api.Assertions.assertThat;

import com.eveassist.IntegrationTest;
import com.eveassist.market.internal.PriceStatistic;
import com.eveassist.market.internal.PriceStatistics;
import com.eveassist.market.internal.PriceStatisticsRepository;
import com.eveassist.market.internal.SnapshotPrice;
import com.eveassist.sde.TypeId;
import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.atomic.AtomicInteger;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.springframework.boot.test.system.CapturedOutput;
import org.springframework.boot.test.system.OutputCaptureExtension;
import org.springframework.beans.factory.annotation.Autowired;

@ExtendWith(OutputCaptureExtension.class)
class PriceStatisticsIT extends IntegrationTest {

    /** Each test has a region of its own, since summing up and purging work on a region. */
    private static final AtomicInteger REGIONS = new AtomicInteger(99_000_000);
    private static final TypeId ORE = new TypeId(9_900_101);
    private static final TypeId SHIP = new TypeId(9_900_102);

    @Autowired
    PriceStatisticsRepository repository;

    private final int region = REGIONS.incrementAndGet();

    private PriceStatistics statistics() {
        return new PriceStatistics(repository, () -> Set.of(ORE, SHIP));
    }

    private static SnapshotPrice price(String sell, String buy) {
        return new SnapshotPrice(sell == null ? null : new BigDecimal(sell), buy == null ? null : new BigDecimal(buy));
    }

    private void load(String at, String sell, String buy) {
        statistics().record(region, Map.of(ORE, price(sell, buy)), Instant.parse(at));
    }

    private void sumUp(String at) {
        statistics().sumUp(region, Instant.parse(at));
    }

    private static void is(BigDecimal actual, String expected) {
        assertThat(actual).isEqualByComparingTo(expected);
    }

    @Test
    void sumsUpEachSideOfAFinishedDay() {
        load("2026-11-29T00:00:00Z", "10", "8");
        load("2026-11-29T00:30:00Z", "12", null);
        load("2026-11-29T01:00:00Z", "14", "6");
        load("2026-11-29T23:59:59Z", "20", null);

        sumUp("2026-11-30T00:00:00Z");

        var days = repository.days(region, ORE);
        assertThat(days).extracting(PriceStatistic::buy).containsExactly(false, true);
        var sell = days.getFirst();
        assertThat(sell.from()).isEqualTo(LocalDate.parse("2026-11-29"));
        assertThat(sell.loads()).isEqualTo(4);
        assertThat(sell.samples()).isEqualTo(4);
        is(sell.mean(), "14");
        // deviations -4, -2, 0, 6: squares 16 + 4 + 0 + 36 = 56, over 4 = 14
        is(sell.stdDev(), "3.741657");
        is(sell.median(), "13");
        is(sell.highest(), "20");
        is(sell.lowest(), "10");
        var buy = days.get(1);
        assertThat(buy.loads()).isEqualTo(4);
        assertThat(buy.samples()).isEqualTo(2);
        is(buy.mean(), "7");
        is(buy.stdDev(), "1");
        is(buy.median(), "7");
    }

    @Test
    void saysHowManyRowsItWroteAndHowLongThatTook(CapturedOutput output) {
        load("2026-11-29T12:00:00Z", "10", "8");

        sumUp("2026-11-30T00:10:00Z");

        assertThat(output.getOut()).containsPattern(
                "Price statistics: 2 rows of finished days written for region " + region + " in \\d+(\\.\\d)?s");
    }

    @Test
    void leavesTodayAloneAndSumsUpADayOnce() {
        load("2026-11-29T12:00:00Z", "10", null);
        load("2026-11-30T00:00:00Z", "99", null);

        sumUp("2026-11-30T23:59:00Z");
        sumUp("2026-11-30T23:59:30Z");

        assertThat(repository.days(region, ORE)).extracting(PriceStatistic::from)
                .containsExactly(LocalDate.parse("2026-11-29"));
        assertThat(repository.waiting(region, ORE)).isEqualTo(1);
    }

    @Test
    void countsTheLoadsOfADayAcrossItemsSoAMissingPriceIsNotAMissedLoad() {
        var both = new HashMap<TypeId, SnapshotPrice>();
        both.put(ORE, price("10", null));
        both.put(SHIP, price("100", null));
        statistics().record(region, both, Instant.parse("2026-11-29T10:00:00Z"));
        statistics().record(region, Map.of(SHIP, price("101", null)), Instant.parse("2026-11-29T10:30:00Z"));

        sumUp("2026-11-30T00:10:00Z");

        assertThat(repository.days(region, ORE)).singleElement().satisfies(day -> {
            assertThat(day.loads()).isEqualTo(2);
            assertThat(day.samples()).isEqualTo(1);
        });
    }

    @Test
    void aMonthHasTheMeanAndDeviationOfAllItsSamplesAndTheMedianOfItsDaysMedians() {
        load("2026-10-01T10:00:00Z", "10", null);
        load("2026-10-01T11:00:00Z", "12", null);
        load("2026-10-01T12:00:00Z", "14", null);
        sumUp("2026-10-02T00:00:00Z");
        load("2026-10-02T10:00:00Z", "30", null);
        sumUp("2026-10-03T00:00:00Z");
        load("2026-10-03T10:00:00Z", "16", null);
        load("2026-10-03T11:00:00Z", "20", null);
        // the month is not over, so there is none yet
        sumUp("2026-10-04T00:00:00Z");
        assertThat(repository.months(region, ORE)).isEmpty();
        load("2026-11-01T10:00:00Z", "50", null);

        sumUp("2026-11-02T00:00:00Z");

        assertThat(repository.months(region, ORE)).singleElement().satisfies(month -> {
            assertThat(month.from()).isEqualTo(LocalDate.parse("2026-10-01"));
            assertThat(month.days()).isEqualTo(3);
            assertThat(month.samples()).isEqualTo(6);
            assertThat(month.loads()).isEqualTo(6);
            // 10, 12, 14, 30, 16, 20: mean 17, squares 49 + 25 + 9 + 169 + 1 + 9 = 262, over 6 = 43.666...
            is(month.mean(), "17");
            assertThat(month.stdDev().doubleValue()).isCloseTo(Math.sqrt(262.0 / 6), org.assertj.core.data.Offset.offset(0.00001));
            // the days' medians are 12, 30 and 18
            is(month.median(), "18");
            is(month.highest(), "30");
            is(month.lowest(), "10");
        });
    }

    @Test
    void keepsAStoredMonthOnceItsOldestDaysAreGone() {
        load("2026-09-01T10:00:00Z", "10", null);
        load("2026-09-30T10:00:00Z", "20", null);
        sumUp("2026-10-01T00:00:00Z");
        load("2026-11-01T10:00:00Z", "40", null);
        // 61 days after the first of September: that day is removed
        sumUp("2026-11-02T00:00:00Z");
        load("2026-11-02T10:00:00Z", "41", null);

        sumUp("2026-11-03T00:00:00Z");

        assertThat(repository.days(region, ORE)).extracting(PriceStatistic::from)
                .doesNotContain(LocalDate.parse("2026-09-01"));
        assertThat(repository.months(region, ORE)).filteredOn(month -> month.from().getMonthValue() == 9)
                .singleElement().satisfies(month -> assertThat(month.samples()).isEqualTo(2));
    }

    @Test
    void removesDaysAfterSixtyAndMonthsAfterFiveYears() {
        load("2021-10-15T10:00:00Z", "1", null);
        load("2021-11-15T10:00:00Z", "2", null);
        sumUp("2021-12-01T00:00:00Z");
        assertThat(repository.months(region, ORE)).hasSize(2);

        sumUp("2026-11-29T00:00:00Z");

        assertThat(repository.days(region, ORE)).isEmpty();
        assertThat(repository.months(region, ORE)).extracting(PriceStatistic::from)
                .containsExactly(LocalDate.parse("2021-11-01"));
    }

    @Test
    void recordsNothingOfItemsThatAreNotTracked() {
        var other = new TypeId(9_900_103);

        statistics().record(region, Map.of(other, price("1", "1")), Instant.parse("2026-11-29T10:00:00Z"));

        assertThat(repository.waiting(region, other)).isZero();
        assertThat(repository.days(region, other)).isEqualTo(List.of());
    }
}
