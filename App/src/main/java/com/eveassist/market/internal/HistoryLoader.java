package com.eveassist.market.internal;

import com.eveassist.esi.EsiClient;
import com.eveassist.esi.EsiResult;
import com.eveassist.esi.MarketHistoryDay;
import com.eveassist.logging.LogContext;
import com.eveassist.sde.SdeService;
import com.eveassist.sde.TypeId;
import jakarta.annotation.PreDestroy;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.LocalDate;
import java.time.YearMonth;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.TimeoutException;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.function.Supplier;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

/**
 * Reads the history of every item the market sells that a blueprint makes, and of every commodity planetary industry
 * makes, once for each of ESI's days (see {@link HistoryRules#dueBefore}), and keeps what {@link HistoryRules} says. It needs no signed-in user: the data is
 * public and shared. One run at a time. Items are asked for a chunk at a time and each is stored in a transaction of its
 * own, so no database connection is held while ESI is being asked, and a run that is cut off loses nothing it stored.
 */
@Component
public class HistoryLoader {

    private static final Logger log = LoggerFactory.getLogger(HistoryLoader.class);
    private static final int CHUNK = 40;

    private final EsiClient esi;
    private final MarketHistoryRepository history;
    private final Clock clock;
    private final int regionId;
    private final Supplier<Set<TypeId>> items;
    private final int parallel;
    private final Duration shutdownWait;
    private final AtomicBoolean running = new AtomicBoolean();
    /** Makes starting a run and stopping the loader exclude each other, so a stop never misses a run that is starting. */
    private final Object lifecycle = new Object();
    private volatile boolean stopping;
    private volatile CompletableFuture<Void> currentRun = CompletableFuture.completedFuture(null);

    @Autowired
    HistoryLoader(EsiClient esi, MarketHistoryRepository history, Clock clock, SdeService sde,
                  @Value("${eveassist.market.history.parallel:4}") int parallel,
                  @Value("${eveassist.market.history.shutdown-wait:PT10S}") Duration shutdownWait) {
        this(esi, history, clock, ContractPrices.THE_FORGE, () -> itemsOf(sde), parallel, shutdownWait);
    }

    /** The items whose history is kept. */
    public static Set<TypeId> itemsOf(SdeService sde) {
        var result = new HashSet<>(sde.marketProducts());
        result.addAll(sde.planetaryProducts());
        return result;
    }

    public HistoryLoader(EsiClient esi, MarketHistoryRepository history, Clock clock, int regionId,
                         Supplier<Set<TypeId>> items, int parallel, Duration shutdownWait) {
        this.esi = esi;
        this.history = history;
        this.clock = clock;
        this.regionId = regionId;
        this.items = items;
        this.parallel = parallel;
        this.shutdownWait = shutdownWait;
    }

    /**
     * Reads the items that are due, until none is left, a chunk brings nothing (ESI is throttling or down, and the next
     * run tries again), or the application is stopping. An item that fails stays due.
     *
     * @return false when nothing was done, because a run is already going or the application is stopping
     */
    public boolean loadDue() {
        try (var ignored = LogContext.startRun(LogContext.Task.MARKET_HISTORY)) {
            return readIfNoRunIsGoing();
        }
    }

    private boolean readIfNoRunIsGoing() {
        var done = new CompletableFuture<Void>();
        synchronized (lifecycle) {
            if (stopping || !running.compareAndSet(false, true)) {
                log.debug("Market history loading not started: {}", stopping ? "the application is stopping" : "already running");
                return false;
            }
            currentRun = done;
        }
        try {
            readDueItems();
            return true;
        } finally {
            running.set(false);
            done.complete(null);
        }
    }

    private void readDueItems() {
        var readAt = history.fetchTimes(regionId);
        var dueBefore = HistoryRules.dueBefore(clock.instant());
        var due = items.get().stream()
                .filter(item -> readAt.get(item) == null || readAt.get(item).isBefore(dueBefore))
                .sorted(Comparator.comparingInt(TypeId::value)).toList();
        if (due.isEmpty()) {
            log.debug("Market history: nothing is due in region {}", regionId);
            return;
        }
        var started = System.nanoTime();
        log.info("Market history loading started for region {}: {} items due ({} at a time)", regionId, due.size(), parallel);
        var totals = new Totals();
        var outcome = "failed with an error";
        try {
            outcome = readChunks(due, readAt, totals);
            var today = LocalDate.ofInstant(clock.instant(), ZoneOffset.UTC);
            history.purge(regionId, HistoryRules.oldestDayKept(today), HistoryRules.oldestMonthKept(today));
        } finally {
            log.info("Market history loading stopped ({}) after {}: {} read ({} of them unchanged), {} failed, {} still due; "
                            + "lowest ESI error allowance seen: {}{}",
                    outcome, ContractLoader.elapsed(System.nanoTime() - started), totals.read, totals.unchanged,
                    totals.failed, due.size() - totals.read,
                    totals.errorsLeft == null ? "not reported" : totals.errorsLeft.toString(),
                    totals.problem == null ? "" : "; first problem: " + totals.problem);
            if (totals.failed > 0) {
                log.warn("{}", EsiResult.failureLine("market history, " + totals.failed + " items", totals.problem));
            }
        }
    }

    private String readChunks(List<TypeId> due, Map<TypeId, Instant> readAt, Totals totals) {
        try (var threads = Executors.newFixedThreadPool(parallel, Thread.ofVirtual().name("market-history-", 0).factory())) {
            for (int from = 0; from < due.size(); from += CHUNK) {
                if (stopping) {
                    return "application stopping";
                }
                var chunk = due.subList(from, Math.min(due.size(), from + CHUNK));
                var asked = new ArrayList<Future<EsiResult<List<MarketHistoryDay>>>>();
                for (var item : chunk) {
                    if (needsWholeAnswer(readAt.get(item))) {
                        esi.forgetMarketHistory(regionId, item.value());
                    }
                    asked.add(threads.submit(LogContext.wrap(() -> esi.marketHistory(regionId, item.value()))));
                }
                int before = totals.read;
                for (int i = 0; i < chunk.size(); i++) {
                    store(chunk.get(i), answer(asked.get(i)), totals);
                }
                if (totals.read == before) {
                    log.warn("Reading market history made no progress; trying again at the next run");
                    return "no progress, will try again at the next run";
                }
            }
        }
        return totals.failed == 0 ? "all items read" : "all items asked";
    }

    /**
     * A month is summarised from the days ESI sends, and ESI sends none when they are unchanged. So an item's first read
     * of a month asks for them all, or the month before would not be summarised for an item that has not traded since.
     * The same for an item never read, which holds nothing that "unchanged" could stand for.
     */
    private boolean needsWholeAnswer(Instant lastRead) {
        return lastRead == null || YearMonth.from(lastRead.atZone(ZoneOffset.UTC))
                .isBefore(YearMonth.from(clock.instant().atZone(ZoneOffset.UTC)));
    }

    private void store(TypeId item, EsiResult<List<MarketHistoryDay>> result, Totals totals) {
        totals.saw(result.errorsLeft());
        if (result.outcome() == EsiResult.Outcome.FAILED) {
            totals.failed++;
            if (totals.problem == null) {
                totals.problem = "item " + item.value() + ": " + result.problem();
            }
            return;
        }
        var now = clock.instant();
        if (result.outcome() == EsiResult.Outcome.UNCHANGED) {
            history.confirm(regionId, item, now);
            totals.unchanged++;
        } else {
            keep(item, result.data(), now);
        }
        totals.read++;
    }

    private void keep(TypeId item, List<MarketHistoryDay> days, Instant now) {
        var today = LocalDate.ofInstant(now, ZoneOffset.UTC);
        var stored = false;
        try {
            history.store(regionId, item, HistoryRules.daysKept(days, today), HistoryRules.summaries(days, today), now);
            stored = true;
        } finally {
            if (!stored) {
                // otherwise ESI's client would say "unchanged" and the older days would be confirmed as this answer's
                esi.forgetMarketHistory(regionId, item.value());
            }
        }
    }

    private static EsiResult<List<MarketHistoryDay>> answer(Future<EsiResult<List<MarketHistoryDay>>> asked) {
        try {
            return asked.get();
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            return EsiResult.failed("Interrupted while asking ESI");
        } catch (ExecutionException e) {
            return EsiResult.failed("ESI call failed: " + e.getCause());
        }
    }

    private static final class Totals {
        private int read;
        private int unchanged;
        private int failed;
        private String problem;
        /** The fewest errors any answer said were left, or null when none said. */
        private Integer errorsLeft;

        void saw(Integer left) {
            if (left != null && (errorsLeft == null || left < errorsLeft)) {
                errorsLeft = left;
            }
        }
    }

    /**
     * Asks the run to stop and waits for it, so that the database pool is still open while it finishes. The run stops
     * after the chunk it is in. If it has not stopped within {@code shutdownWait}, shutdown goes on without it: each item
     * is stored in one transaction, so nothing is half written.
     */
    @PreDestroy
    public void stop() {
        CompletableFuture<Void> run;
        synchronized (lifecycle) {
            stopping = true;
            run = currentRun;
        }
        try {
            run.get(shutdownWait.toMillis(), TimeUnit.MILLISECONDS);
        } catch (TimeoutException e) {
            log.warn("The market history loader did not stop within {}; shutting down anyway",
                    ContractLoader.elapsed(shutdownWait.toNanos()));
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
        } catch (ExecutionException e) {
            // the run ended with an error, which it has already logged
        }
    }
}
