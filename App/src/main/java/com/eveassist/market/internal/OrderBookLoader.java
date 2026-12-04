package com.eveassist.market.internal;

import com.eveassist.esi.EsiClient;
import com.eveassist.esi.EsiResult;
import com.eveassist.esi.MarketOrder;
import com.eveassist.logging.LogContext;
import jakarta.annotation.PreDestroy;
import java.time.Clock;
import java.time.Duration;
import java.util.List;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.TimeoutException;
import java.util.concurrent.atomic.AtomicBoolean;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

/**
 * Reads the whole order book of the trade hub's region and replaces the price snapshot with what its orders at the hub
 * give, and with each item's sell depth, which the region's other sell orders give. It needs no signed-in user: the data
 * is public and shared. One run at a time, and no database connection is held while ESI is being asked.
 */
@Component
public class OrderBookLoader {

    private static final Logger log = LoggerFactory.getLogger(OrderBookLoader.class);

    private final EsiClient esi;
    private final MarketPriceRepository prices;
    private final PriceStatistics statistics;
    private final Clock clock;
    private final TradeHub hub;
    private final int parallel;
    private final Duration shutdownWait;
    private final AtomicBoolean running = new AtomicBoolean();
    /** Makes starting a run and stopping the loader exclude each other, so a stop never misses a run that is starting. */
    private final Object lifecycle = new Object();
    private final CountDownLatch stopping = new CountDownLatch(1);
    private volatile CompletableFuture<Void> currentRun = CompletableFuture.completedFuture(null);

    @Autowired
    OrderBookLoader(EsiClient esi, MarketPriceRepository prices, PriceStatistics statistics, Clock clock,
                    @Value("${eveassist.market.orders.parallel:4}") int parallel,
                    @Value("${eveassist.market.orders.shutdown-wait:PT10S}") Duration shutdownWait) {
        this(esi, prices, statistics, clock, TradeHub.JITA, parallel, shutdownWait);
    }

    public OrderBookLoader(EsiClient esi, MarketPriceRepository prices, PriceStatistics statistics, Clock clock,
                           TradeHub hub, int parallel, Duration shutdownWait) {
        this.esi = esi;
        this.prices = prices;
        this.statistics = statistics;
        this.clock = clock;
        this.hub = hub;
        this.parallel = parallel;
        this.shutdownWait = shutdownWait;
    }

    /**
     * Loads the book once. When ESI replaced its copy while it was being read, waits half of the time the newer copy has
     * left and reads again, once. That leaves the other half for the read. A load that fails keeps the stored prices, and
     * the next run tries again.
     *
     * @return false when nothing was done, because a run is already going or the application is stopping
     */
    public boolean load() {
        try (var ignored = LogContext.startRun(LogContext.Task.ORDER_BOOK)) {
            return loadIfNoRunIsGoing();
        }
    }

    private boolean loadIfNoRunIsGoing() {
        var done = new CompletableFuture<Void>();
        synchronized (lifecycle) {
            if (stopped()) {
                log.info("Order book loading not started: the application is stopping");
                return false;
            }
            if (!running.compareAndSet(false, true)) {
                log.info("The order book is already being read; skipping this run");
                return false;
            }
            currentRun = done;
        }
        var started = System.nanoTime();
        var outcome = "failed with an error";
        log.info("Order book loading started for region {} ({} pages at a time)", hub.regionId(), parallel);
        try {
            outcome = readAndStore();
            // also after a load that brought nothing: a day ends whether or not ESI answers
            statistics.sumUp(hub.regionId(), clock.instant());
            return true;
        } finally {
            log.info("Order book loading stopped after {}: {}", ContractLoader.elapsed(System.nanoTime() - started), outcome);
            running.set(false);
            done.complete(null);
        }
    }

    private String readAndStore() {
        var result = read();
        if (result.outcome() == EsiResult.Outcome.FAILED && result.expires() != null) {
            var wait = Duration.between(clock.instant(), result.expires()).dividedBy(2);
            log.info("{}; reading again in {}, halfway to its expiry at {}", result.problem(),
                    ContractLoader.elapsed(wait.toNanos()), result.expires());
            if (waitUntilStopped(wait)) {
                return "the application is stopping";
            }
            var again = System.nanoTime();
            result = read();
            log.info("The second read of the order book took {}: {}", ContractLoader.elapsed(System.nanoTime() - again),
                    result.outcome());
        }
        if (result.outcome() == EsiResult.Outcome.UNCHANGED && prices.asOf(hub.regionId()).isEmpty()) {
            // nothing is stored, but ESI's client remembers a copy: the table was emptied, or storing it failed
            esi.forgetRegionMarketOrders(hub.regionId());
            result = read();
        }
        return switch (result.outcome()) {
            case UPDATED -> store(result.data());
            case UNCHANGED -> "unchanged, " + prices.confirm(hub.regionId(), clock.instant()) + " prices confirmed";
            case FAILED -> {
                if (stopped()) {
                    // the read gave up because it was asked to, which says nothing about ESI
                    yield "the application is stopping";
                }
                log.warn("{}", EsiResult.failureLine("order book", result.problem()));
                yield "not loaded: " + result.problem();
            }
        };
    }

    private EsiResult<List<MarketOrder>> read() {
        // the hub's orders give the prices; the sell orders elsewhere in the region give the sell depth
        return esi.regionMarketOrders(hub.regionId(), order -> order.locationId() == hub.stationId() || !order.buy(), parallel,
                this::stopped);
    }

    private String store(List<MarketOrder> orders) {
        var items = SnapshotPricing.prices(orders, hub.stationId());
        var priced = SnapshotPricing.pricesOnly(items);
        var depths = SnapshotPricing.depthsOnly(items);
        var now = clock.instant();
        var stored = false;
        try {
            prices.replace(hub.regionId(), priced, depths, now);
            statistics.record(hub.regionId(), priced, now);
            stored = true;
        } finally {
            if (!stored) {
                // otherwise ESI's client would say "unchanged" and the older prices would be confirmed as this copy's
                esi.forgetRegionMarketOrders(hub.regionId());
            }
        }
        var atHub = orders.stream().filter(order -> order.locationId() == hub.stationId()).count();
        return priced.size() + " items priced from " + atHub + " orders at the hub, with " + (orders.size() - atHub)
                + " sell orders elsewhere in the region";
    }

    private boolean stopped() {
        return stopping.getCount() == 0;
    }

    /** Waits that long, and says whether the application began to stop meanwhile. */
    private boolean waitUntilStopped(Duration wait) {
        try {
            return stopping.await(Math.max(0, wait.toMillis()), TimeUnit.MILLISECONDS);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            return true;
        }
    }

    /**
     * Asks the run to stop and waits for it, so that the database pool is still open while it finishes. A run that is
     * waiting for the next copy ends at once, and one that is reading asks for no more pages. Prices are replaced in one
     * transaction, so a run that is cut off leaves nothing half written.
     */
    @PreDestroy
    public void stop() {
        CompletableFuture<Void> run;
        synchronized (lifecycle) {
            stopping.countDown();
            run = currentRun;
        }
        try {
            run.get(shutdownWait.toMillis(), TimeUnit.MILLISECONDS);
        } catch (TimeoutException e) {
            log.warn("The order book loader did not stop within {}; shutting down anyway",
                    ContractLoader.elapsed(shutdownWait.toNanos()));
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
        } catch (ExecutionException e) {
            // the run ended with an error, which it has already logged
        }
    }
}
