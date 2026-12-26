package com.eveassist.market;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.when;

import com.eveassist.IntegrationTest;
import com.eveassist.esi.EsiResult;
import com.eveassist.esi.MarketHistoryDay;
import com.eveassist.esi.MarketOrder;
import com.eveassist.identity.internal.AccountDeletion;
import com.eveassist.identity.internal.KeycloakAdmin;
import com.eveassist.market.internal.HistoryLoader;
import com.eveassist.market.internal.MarketHistoryRepository;
import com.eveassist.market.internal.MonthSummary;
import com.eveassist.sde.SdeService;
import com.eveassist.sde.TypeId;
import java.math.BigDecimal;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneOffset;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.stream.Collectors;
import java.util.stream.IntStream;
import java.util.stream.Stream;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.springframework.boot.test.system.CapturedOutput;
import org.springframework.boot.test.system.OutputCaptureExtension;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.test.context.bean.override.mockito.MockitoBean;

@ExtendWith(OutputCaptureExtension.class)
class HistoryLoaderIT extends IntegrationTest {

    private static final Instant NOON = Instant.parse("2026-11-29T12:00:00Z");
    /** Each test has a region of its own, since a run purges its region. */
    private static final AtomicInteger REGIONS = new AtomicInteger(98_000_000);
    private static final TypeId SHIP = new TypeId(9_800_001);
    private static final TypeId UNTRADED = new TypeId(9_800_002);
    private static final TypeId BROKEN = new TypeId(9_800_005);

    @Autowired
    MarketHistoryRepository history;

    @Autowired
    AccountDeletion deletion;

    @MockitoBean
    KeycloakAdmin keycloak;

    private final int region = REGIONS.incrementAndGet();

    @Autowired
    SdeService sde;

    /** An ESI that gives each item the days set for it, none for the rest, and fails the items set as broken. */
    private static class Histories implements OrdersEsi {
        final Map<Integer, List<MarketHistoryDay>> days = new ConcurrentHashMap<>();
        final Set<Integer> broken = ConcurrentHashMap.newKeySet();
        final List<Integer> asked = new CopyOnWriteArrayList<>();
        final List<Integer> forgotten = new CopyOnWriteArrayList<>();
        final Set<Integer> unchanged = ConcurrentHashMap.newKeySet();
        final List<String> runs = new CopyOnWriteArrayList<>();

        @Override
        public void forgetMarketHistory(int regionId, int typeId) {
            forgotten.add(typeId);
        }

        @Override
        public EsiResult<List<MarketOrder>> marketOrders(int regionId, int typeId) {
            throw new UnsupportedOperationException();
        }

        @Override
        public EsiResult<List<MarketHistoryDay>> marketHistory(int regionId, int typeId) {
            asked.add(typeId);
            runs.add(org.slf4j.MDC.get("task") + " " + org.slf4j.MDC.get("runId"));
            if (unchanged.contains(typeId) && !forgotten.contains(typeId)) {
                return EsiResult.unchanged(NOON.plusSeconds(3600));
            }
            return broken.contains(typeId)
                    ? EsiResult.failed("ESI answered 500")
                    : EsiResult.updated(days.getOrDefault(typeId, List.of()), NOON.plusSeconds(3600));
        }
    }

    private HistoryLoader loader(Histories esi, Instant now, Set<TypeId> items) {
        return new HistoryLoader(esi, history, Clock.fixed(now, ZoneOffset.UTC), region, () -> items, 4,
                Duration.ofSeconds(10));
    }

    private static MarketHistoryDay day(String date, long volume) {
        return new MarketHistoryDay(LocalDate.parse(date), new BigDecimal("10.00"), new BigDecimal("11"),
                new BigDecimal("9"), volume, 1);
    }

    private static Set<TypeId> manyItems(int count) {
        return IntStream.range(0, count).mapToObj(i -> new TypeId(9_810_000 + i)).collect(Collectors.toSet());
    }

    @Test
    void readsWhatBlueprintsMakeAndWhatPlanetaryIndustryMakes() {
        assertThat(HistoryLoader.itemsOf(sde))
                .containsAll(sde.marketProducts())
                .containsAll(sde.planetaryProducts())
                .hasSize((int) Stream.concat(sde.marketProducts().stream(), sde.planetaryProducts().stream())
                        .distinct().count());
        assertThat(sde.planetaryProducts()).isNotEmpty();
    }

    @Test
    void storesTheLastSixtyDaysAndASummaryOfEachFinishedMonth() {
        var esi = new Histories();
        esi.days.put(SHIP.value(), List.of(day("2025-10-15", 1), day("2026-08-10", 2), day("2026-10-01", 3),
                day("2026-10-02", 4), day("2026-11-28", 5)));

        assertThat(loader(esi, NOON, Set.of(SHIP, UNTRADED)).loadDue()).isTrue();

        assertThat(history.days(region, SHIP)).containsExactly(day("2026-10-01", 3), day("2026-10-02", 4), day("2026-11-28", 5));
        assertThat(history.months(region, SHIP)).extracting(MonthSummary::month, MonthSummary::volume, MonthSummary::daysTraded)
                .containsExactly(org.assertj.core.groups.Tuple.tuple(LocalDate.parse("2026-08-01"), 2L, 1),
                        org.assertj.core.groups.Tuple.tuple(LocalDate.parse("2026-10-01"), 7L, 2));
        // read, and found not to have traded: not the same as never read
        assertThat(history.days(region, UNTRADED)).isEmpty();
        assertThat(history.fetchedAt(region, UNTRADED)).contains(NOON);
        assertThat(history.fetchedAt(region, new TypeId(9_800_099))).isEmpty();
    }

    @Test
    void asksForAnItemOnceForEachOfEsisDays() {
        var esi = new Histories();
        var items = Set.of(SHIP);

        loader(esi, NOON, items).loadDue();
        loader(esi, Instant.parse("2026-11-30T11:09:00Z"), items).loadDue();
        assertThat(esi.asked).hasSize(1);

        loader(esi, Instant.parse("2026-11-30T11:10:00Z"), items).loadDue();
        assertThat(esi.asked).hasSize(2);
    }

    @Test
    void anItemThatFailsStaysDueAndTheOthersAreStored() {
        var esi = new Histories();
        esi.broken.add(SHIP.value());

        loader(esi, NOON, Set.of(SHIP, UNTRADED)).loadDue();

        assertThat(history.fetchedAt(region, SHIP)).isEmpty();
        assertThat(history.fetchedAt(region, UNTRADED)).isPresent();

        esi.broken.clear();
        esi.asked.clear();
        loader(esi, NOON.plusSeconds(900), Set.of(SHIP, UNTRADED)).loadDue();

        assertThat(esi.asked).containsExactly(SHIP.value());
    }

    @Test
    void keepsAStoredMonthWhenALaterAnswerHasFewerOfItsDays() {
        var esi = new Histories();
        esi.days.put(SHIP.value(), List.of(day("2026-08-10", 2), day("2026-08-11", 3), day("2026-09-01", 1)));
        loader(esi, NOON, Set.of(SHIP)).loadDue();

        // the next day: August is cut short, and September has gained a day
        esi.days.put(SHIP.value(), List.of(day("2026-08-11", 3), day("2026-09-01", 1), day("2026-09-02", 6)));
        loader(esi, NOON.plus(Duration.ofDays(1)), Set.of(SHIP)).loadDue();

        assertThat(history.months(region, SHIP)).extracting(MonthSummary::volume).containsExactly(5L, 7L);
    }

    @Test
    void anUnchangedItemKeepsWhatIsStoredAndIsNotDueAgain() {
        var esi = new Histories();
        esi.days.put(SHIP.value(), List.of(day("2026-10-01", 3), day("2026-11-28", 5)));
        loader(esi, NOON, Set.of(SHIP)).loadDue();
        esi.forgotten.clear();
        esi.unchanged.add(SHIP.value());
        var nextDay = NOON.plus(Duration.ofDays(1));

        loader(esi, nextDay, Set.of(SHIP)).loadDue();
        loader(esi, nextDay.plusSeconds(900), Set.of(SHIP)).loadDue();

        assertThat(esi.asked).hasSize(2);
        assertThat(esi.forgotten).isEmpty();
        assertThat(history.days(region, SHIP)).hasSize(2);
        assertThat(history.fetchedAt(region, SHIP)).contains(nextDay);
    }

    @Test
    void asksForTheWholeHistoryWhenAnItemIsFirstReadAndAtItsFirstReadOfAMonth() {
        var esi = new Histories();
        esi.unchanged.add(SHIP.value());
        esi.days.put(SHIP.value(), List.of(day("2026-11-20", 4)));

        loader(esi, NOON, Set.of(SHIP)).loadDue();

        // nothing is stored, so "unchanged" would stand for nothing
        assertThat(esi.forgotten).containsExactly(SHIP.value());
        assertThat(history.days(region, SHIP)).hasSize(1);
        assertThat(history.months(region, SHIP)).isEmpty();
        esi.forgotten.clear();

        // December: ESI's answer is the same, but November has finished and needs its days to be summarised
        loader(esi, Instant.parse("2026-12-01T12:00:00Z"), Set.of(SHIP)).loadDue();

        assertThat(esi.forgotten).containsExactly(SHIP.value());
        assertThat(history.months(region, SHIP)).extracting(MonthSummary::month)
                .containsExactly(LocalDate.parse("2026-11-01"));
    }

    @Test
    void forgetsAnItemsCopyWhenItsDaysCouldNotBeStored() {
        var esi = new Histories();
        loader(esi, NOON, Set.of(SHIP)).loadDue();
        esi.forgotten.clear();
        // the same day twice breaks the table's key
        esi.days.put(SHIP.value(), List.of(day("2026-11-28", 1), day("2026-11-28", 2)));

        assertThatThrownBy(() -> loader(esi, NOON.plus(Duration.ofDays(1)), Set.of(SHIP)).loadDue())
                .isInstanceOf(RuntimeException.class);

        assertThat(esi.forgotten).containsExactly(SHIP.value());
        assertThat(history.fetchedAt(region, SHIP)).contains(NOON);
    }

    @Test
    void removesWhatIsTooOldAlsoOfItemsThatWereNotRead() {
        var gone = new TypeId(9_800_003);
        history.store(region, gone, List.of(day("2026-09-29", 1), day("2026-09-30", 2)), List.of(
                new MonthSummary(LocalDate.parse("2021-10-01"), 1, 1, BigDecimal.ONE, BigDecimal.ONE, BigDecimal.ONE, 1),
                new MonthSummary(LocalDate.parse("2021-11-01"), 1, 1, BigDecimal.ONE, BigDecimal.ONE, BigDecimal.ONE, 1)),
                NOON.minus(Duration.ofDays(30)));

        loader(new Histories(), NOON, Set.of(SHIP)).loadDue();

        assertThat(history.days(region, gone)).containsExactly(day("2026-09-30", 2));
        assertThat(history.months(region, gone)).extracting(MonthSummary::month).containsExactly(LocalDate.parse("2021-11-01"));
    }

    @Test
    void logsTheLowestErrorAllowanceAnyAnswerOfTheRunReported(CapturedOutput output) {
        var esi = new Histories() {
            @Override
            public EsiResult<List<MarketHistoryDay>> marketHistory(int regionId, int typeId) {
                var result = super.marketHistory(regionId, typeId);
                // the failed item reports the least, and the untraded one nothing
                return typeId == SHIP.value() ? result.withErrorsLeft(90)
                        : typeId == BROKEN.value() ? result.withErrorsLeft(73) : result;
            }
        };
        esi.broken.add(BROKEN.value());

        loader(esi, NOON, Set.of(SHIP, UNTRADED, BROKEN)).loadDue();

        assertThat(output.getOut())
                .contains("2 read (0 of them unchanged), 1 failed, 1 still due; lowest ESI error allowance seen: 73");

        loader(new Histories(), NOON, Set.of(new TypeId(9_800_004))).loadDue();

        assertThat(output.getOut()).contains("lowest ESI error allowance seen: not reported");
    }

    @Test
    void stopsAfterAChunkThatBringsNothing() {
        var esi = new Histories();
        var items = manyItems(100);
        items.forEach(item -> esi.broken.add(item.value()));

        loader(esi, NOON, items).loadDue();

        assertThat(esi.asked).hasSize(40);
    }

    @Test
    void readsEveryChunk() {
        var esi = new Histories();

        loader(esi, NOON, manyItems(100)).loadDue();

        assertThat(esi.asked).hasSize(100);
    }

    @Test
    void runsOneAtATimeAndStoppingEndsTheRunAfterItsChunk() throws Exception {
        var inside = new CountDownLatch(1);
        var release = new CountDownLatch(1);
        var esi = new Histories() {
            @Override
            public EsiResult<List<MarketHistoryDay>> marketHistory(int regionId, int typeId) {
                inside.countDown();
                try {
                    release.await(10, TimeUnit.SECONDS);
                } catch (InterruptedException e) {
                    Thread.currentThread().interrupt();
                }
                return super.marketHistory(regionId, typeId);
            }
        };
        var loader = loader(esi, NOON, manyItems(100));
        var run = Thread.ofVirtual().start(loader::loadDue);
        assertThat(inside.await(10, TimeUnit.SECONDS)).isTrue();

        assertThat(loader.loadDue()).isFalse();

        var stop = Thread.ofVirtual().start(loader::stop);
        Thread.sleep(200);
        release.countDown();
        stop.join(Duration.ofSeconds(10));
        run.join(Duration.ofSeconds(10));

        assertThat(run.isAlive()).isFalse();
        assertThat(esi.asked).hasSize(40);
    }

    @Test
    void deletingAnAccountLeavesTheHistory() {
        var sub = newSub();
        viewerFor(sub);
        when(keycloak.deleteUser(anyString())).thenReturn(true);
        var esi = new Histories();
        esi.days.put(SHIP.value(), List.of(day("2026-10-01", 3), day("2026-11-28", 5)));
        loader(esi, NOON, Set.of(SHIP)).loadDue();

        deletion.delete(sub);

        assertThat(history.days(region, SHIP)).hasSize(2);
        assertThat(history.months(region, SHIP)).hasSize(1);
    }

    @Test
    void everyEsiCallOfARunCarriesItsTaskAndRunId() {
        var esi = new Histories();

        loader(esi, NOON, manyItems(12)).loadDue();

        assertThat(esi.runs).hasSize(12).containsOnly(esi.runs.getFirst());
        assertThat(esi.runs.getFirst()).matches("market-history [0-9a-f]{8}");
    }

    @Test
    void aRunWithItemsThatFailedWarnsOnceWithHowMany(CapturedOutput output) {
        var esi = new Histories();
        esi.broken.add(BROKEN.value());

        loader(esi, NOON, Set.of(SHIP, BROKEN)).loadDue();

        assertThat(esiFailures(output)).singleElement().asString()
                .contains("(market history, 1 items): item " + BROKEN.value() + ": ESI answered 500", "[market-history ");
    }
}
