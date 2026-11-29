package com.eveassist.market.internal;

import com.eveassist.sde.SdeService;
import com.eveassist.sde.TypeId;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneOffset;
import java.util.Map;
import java.util.Set;
import java.util.function.Supplier;
import java.util.stream.Collectors;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Component;

/**
 * Collects EveAssist's own price history from the loads of the order book: the prices of the tracked items (the buildable
 * products the market sells and what they are built from), summed up for each finished day in UTC and kept like ESI's
 * history, by day for a rolling {@value HistoryRules#DAYS_KEPT} days and by month for
 * {@value HistoryRules#YEARS_OF_MONTHS_KEPT} years.
 */
@Component
public class PriceStatistics {

    private static final Logger log = LoggerFactory.getLogger(PriceStatistics.class);

    private final PriceStatisticsRepository statistics;
    private final Supplier<Set<TypeId>> tracked;

    @Autowired
    PriceStatistics(PriceStatisticsRepository statistics, SdeService sde) {
        this(statistics, sde::marketProductsAndMaterials);
    }

    public PriceStatistics(PriceStatisticsRepository statistics, Supplier<Set<TypeId>> tracked) {
        this.statistics = statistics;
        this.tracked = tracked;
    }

    /** Takes the tracked items' prices from one load. */
    public void record(int regionId, Map<TypeId, SnapshotPrice> prices, Instant takenAt) {
        var items = tracked.get();
        statistics.record(regionId, prices.entrySet().stream().filter(price -> items.contains(price.getKey()))
                .collect(Collectors.toMap(Map.Entry::getKey, Map.Entry::getValue)), takenAt);
    }

    /** Sums up the days that are over, and removes what is too old to keep. */
    public void sumUp(int regionId, Instant now) {
        var today = LocalDate.ofInstant(now, ZoneOffset.UTC);
        var started = System.nanoTime();
        var written = statistics.sumUp(regionId, today);
        statistics.purge(regionId, HistoryRules.oldestDayKept(today), HistoryRules.oldestMonthKept(today));
        if (written > 0) {
            log.info("Price statistics: {} rows of finished days written for region {} in {}", written, regionId,
                    ContractLoader.elapsed(System.nanoTime() - started));
        }
    }
}
