package com.eveassist.market.internal;

import com.eveassist.esi.MarketHistoryDay;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalTime;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.List;
import java.util.TreeMap;
import java.util.stream.Collectors;

/** What of an item's history is kept, and when it is read again. Every date is in UTC, as ESI's are. */
final class HistoryRules {

    static final int DAYS_KEPT = 60;
    static final int YEARS_OF_MONTHS_KEPT = 5;
    /** ESI's answer reaches back about 14 months, so this many finished months are surely whole in it. */
    static final int MONTHS_SUMMARISED = 12;
    /**
     * ESI replaces the history once a day at about 11:05 (its copy of 2026-11-29 was dated 11:03, and of 2026-11-26 11:05:50),
     * so a read from this time on has the new day.
     */
    static final LocalTime NEW_DAY_AVAILABLE = LocalTime.of(11, 10);

    private HistoryRules() {
    }

    /** An item read before this time is due to be read again. */
    static Instant dueBefore(Instant now) {
        var today = LocalDate.ofInstant(now, ZoneOffset.UTC);
        var todays = today.atTime(NEW_DAY_AVAILABLE).toInstant(ZoneOffset.UTC);
        return now.isBefore(todays) ? today.minusDays(1).atTime(NEW_DAY_AVAILABLE).toInstant(ZoneOffset.UTC) : todays;
    }

    static LocalDate oldestDayKept(LocalDate today) {
        return today.minusDays(DAYS_KEPT);
    }

    static LocalDate oldestMonthKept(LocalDate today) {
        return today.withDayOfMonth(1).minusYears(YEARS_OF_MONTHS_KEPT);
    }

    static List<MarketHistoryDay> daysKept(List<MarketHistoryDay> days, LocalDate today) {
        var oldest = oldestDayKept(today);
        return days.stream().filter(day -> !day.day().isBefore(oldest)).toList();
    }

    /** A summary of each of the last finished months in which the item traded, oldest first. */
    static List<MonthSummary> summaries(List<MarketHistoryDay> days, LocalDate today) {
        var thisMonth = today.withDayOfMonth(1);
        var first = thisMonth.minusMonths(MONTHS_SUMMARISED);
        var months = days.stream()
                .filter(day -> !day.day().isBefore(first) && day.day().isBefore(thisMonth))
                .collect(Collectors.groupingBy(day -> day.day().withDayOfMonth(1), TreeMap::new, Collectors.toList()));
        var result = new ArrayList<MonthSummary>();
        months.forEach((month, of) -> result.add(summary(month, of)));
        return result;
    }

    private static MonthSummary summary(LocalDate month, List<MarketHistoryDay> days) {
        long volume = 0;
        long orders = 0;
        var worth = BigDecimal.ZERO;
        var highest = days.getFirst().highest();
        var lowest = days.getFirst().lowest();
        for (var day : days) {
            volume += day.volume();
            orders += day.orderCount();
            worth = worth.add(day.average().multiply(BigDecimal.valueOf(day.volume())));
            highest = highest.max(day.highest());
            lowest = lowest.min(day.lowest());
        }
        return new MonthSummary(month, volume, days.size(),
                worth.divide(BigDecimal.valueOf(volume), 2, RoundingMode.HALF_UP), highest, lowest, orders);
    }
}
