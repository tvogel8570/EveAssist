package com.eveassist.market;

import static org.assertj.core.api.Assertions.assertThat;

import com.eveassist.IntegrationTest;
import com.eveassist.esi.MarketHistoryDay;
import com.eveassist.market.internal.MarketHistoryRepository;
import com.eveassist.sde.TypeId;
import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.util.List;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.jdbc.core.simple.JdbcClient;

/** The figures come from The Forge's history, so this clears that region's rows of its own items first. */
class MarketHistoryServiceIT extends IntegrationTest {

    private static final int THE_FORGE = 10000002;
    private static final TypeId BUSY = new TypeId(9_700_501);
    private static final TypeId QUIET = new TypeId(9_700_502);
    private static final TypeId UNREAD = new TypeId(9_700_503);

    @Autowired
    MarketHistoryService history;

    @Autowired
    MarketHistoryRepository repository;

    @Autowired
    JdbcClient jdbc;

    @BeforeEach
    void emptyTheForge() {
        for (var table : new String[] {"market_history", "market_history_fetch"}) {
            jdbc.sql("DELETE FROM " + table + " WHERE region_id = :region").param("region", THE_FORGE).update();
        }
    }

    private static MarketHistoryDay day(String date, String average, long volume) {
        return new MarketHistoryDay(LocalDate.parse(date), new BigDecimal(average), new BigDecimal(average),
                new BigDecimal(average), volume, 1);
    }

    private void store(TypeId type, MarketHistoryDay... days) {
        repository.store(THE_FORGE, type, List.of(days), List.of(), Instant.parse("2026-11-29T12:00:00Z"));
    }

    @Test
    void worksOutTheLastFifteenDaysEndingWithTheLatestDayStored() {
        // 14 November is the 15th day counted back from the 28th; the 13th is outside
        store(BUSY, day("2026-11-13", "1000", 1000), day("2026-11-14", "10", 20), day("2026-11-28", "40", 10));
        store(QUIET);

        var figures = history.figures(List.of(BUSY, QUIET, UNREAD));

        assertThat(figures).containsOnlyKeys(BUSY, QUIET);
        var busy = figures.get(BUSY);
        assertThat(busy.daysTraded()).isEqualTo(2);
        // 30 units and 600 ISK over 15 days, an average of 20
        assertThat(busy.unitsPerDay()).isEqualByComparingTo("2");
        assertThat(busy.iskPerDay()).isEqualByComparingTo("40");
        assertThat(busy.averagePrice()).isEqualByComparingTo("20");
        var quiet = figures.get(QUIET);
        assertThat(quiet.daysTraded()).isZero();
        assertThat(quiet.unitsPerDay()).isZero();
        assertThat(quiet.averagePrice()).isNull();
    }

    @Test
    void anItemReadBeforeAnyHistoryIsStoredHasTradedNothingAndNoItemsAskedGivesNone() {
        store(QUIET);

        assertThat(history.figures(List.of(QUIET)).get(QUIET).daysTraded()).isZero();
        assertThat(history.figures(List.of())).isEmpty();
    }
}
