package com.eveassist.market.internal;

import static org.assertj.core.api.Assertions.assertThat;

import com.eveassist.esi.MarketHistoryDay;
import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

class HistoryRulesTest {

    private static final LocalDate TODAY = LocalDate.parse("2026-11-29");

    private static MarketHistoryDay day(String date, String average, String highest, String lowest, long volume, long orders) {
        return new MarketHistoryDay(LocalDate.parse(date), new BigDecimal(average), new BigDecimal(highest),
                new BigDecimal(lowest), volume, orders);
    }

    private static MarketHistoryDay day(String date) {
        return day(date, "1", "1", "1", 1, 1);
    }

    @ParameterizedTest
    @CsvSource({
            "2026-11-29T11:09:59Z, 2026-11-28T11:10:00Z",
            "2026-11-29T11:10:00Z, 2026-11-29T11:10:00Z",
            "2026-11-29T23:59:00Z, 2026-11-29T11:10:00Z",
            "2026-12-01T00:00:00Z, 2026-11-30T11:10:00Z"})
    void anItemIsDueWhenItWasReadBeforeTheLatestNewDay(Instant now, Instant dueBefore) {
        assertThat(HistoryRules.dueBefore(now)).isEqualTo(dueBefore);
    }

    @Test
    void keepsSixtyDays() {
        var days = List.of(day("2026-09-29"), day("2026-09-30"), day("2026-11-28"));

        assertThat(HistoryRules.daysKept(days, TODAY)).extracting(MarketHistoryDay::day)
                .containsExactly(LocalDate.parse("2026-09-30"), LocalDate.parse("2026-11-28"));
    }

    @Test
    void summarisesAMonthByItsTotalsWithTheAverageWeightedByVolume() {
        var summaries = HistoryRules.summaries(List.of(
                day("2026-10-01", "10.00", "12", "9", 1, 2),
                day("2026-10-15", "20.00", "25", "18", 2, 3),
                day("2026-10-31", "20.00", "21", "8.5", 4, 1)), TODAY);

        // (10 + 40 + 80) / 7 = 18.571...
        assertThat(summaries).containsExactly(new MonthSummary(LocalDate.parse("2026-10-01"), 7, 3,
                new BigDecimal("18.57"), new BigDecimal("25"), new BigDecimal("8.5"), 6));
    }

    @Test
    void summarisesOnlyTheLastTwelveFinishedMonthsThatHadTrade() {
        var summaries = HistoryRules.summaries(List.of(
                day("2025-10-31"), day("2025-11-01"), day("2026-03-05"), day("2026-10-31"), day("2026-11-01"),
                day("2026-11-28")), TODAY);

        assertThat(summaries).extracting(MonthSummary::month).containsExactly(
                LocalDate.parse("2025-11-01"), LocalDate.parse("2026-03-01"), LocalDate.parse("2026-10-01"));
    }

    @Test
    void keepsMonthsForFiveYears() {
        assertThat(HistoryRules.oldestMonthKept(TODAY)).isEqualTo(LocalDate.parse("2021-11-01"));
    }
}
