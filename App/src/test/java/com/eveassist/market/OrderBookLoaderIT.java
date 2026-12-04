package com.eveassist.market;

import org.springframework.boot.test.system.OutputCaptureExtension;
import org.springframework.boot.test.system.CapturedOutput;
import org.junit.jupiter.api.extension.ExtendWith;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.eveassist.IntegrationTest;
import com.eveassist.esi.EsiResult;
import com.eveassist.esi.MarketOrder;
import com.eveassist.market.internal.MarketPriceRepository;
import com.eveassist.market.internal.OrderBookLoader;
import com.eveassist.market.internal.OrderRepository;
import com.eveassist.market.internal.PriceQuoting;
import com.eveassist.market.internal.PriceStatistics;
import com.eveassist.market.internal.PriceStatisticsRepository;
import com.eveassist.market.internal.SellDepth;
import com.eveassist.market.internal.SnapshotPrice;
import com.eveassist.market.internal.TradeHub;
import com.eveassist.sde.TypeId;
import java.math.BigDecimal;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicReference;
import java.util.function.BooleanSupplier;
import java.util.function.Predicate;
import java.util.function.Supplier;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;

@ExtendWith(OutputCaptureExtension.class)
class OrderBookLoaderIT extends IntegrationTest {

    private static final Instant NOON = Instant.parse("2026-11-29T12:00:00Z");
    private static final Duration SHUTDOWN_WAIT = Duration.ofSeconds(10);
    /** Each test has a region of its own, since a load replaces everything stored for its region. */
    private static final AtomicInteger REGIONS = new AtomicInteger(97_000_000);
    private static final TypeId MINERAL = new TypeId(9_700_001);
    private static final TypeId SHIP = new TypeId(9_700_002);
    private static final TypeId ELSEWHERE = new TypeId(9_700_003);

    @Autowired
    MarketPriceRepository prices;

    @Autowired
    OrderRepository orderRepository;

    @Autowired
    PriceStatisticsRepository statistics;

    private final TradeHub hub = new TradeHub(REGIONS.incrementAndGet(), 60003760L);

    /** An ESI whose answers to the whole order book are given in turn. */
    private static class Scripted implements OrdersEsi {
        final ArrayDeque<Supplier<EsiResult<List<MarketOrder>>>> answers = new ArrayDeque<>();
        final List<String> calls = new ArrayList<>();
        final List<String> runs = new ArrayList<>();

        Scripted answer(EsiResult<List<MarketOrder>> result) {
            answers.add(() -> result);
            return this;
        }

        @Override
        public EsiResult<List<MarketOrder>> marketOrders(int regionId, int typeId) {
            throw new UnsupportedOperationException();
        }

        @Override
        public EsiResult<List<MarketOrder>> regionMarketOrders(
                int regionId, Predicate<MarketOrder> keep, int atOnce, BooleanSupplier stop) {
            calls.add("read");
            runs.add(org.slf4j.MDC.get("task") + " " + org.slf4j.MDC.get("runId"));
            var result = answers.remove().get();
            return result.map(orders -> orders.stream().filter(keep).toList());
        }

        @Override
        public void forgetRegionMarketOrders(int regionId) {
            calls.add("forget");
        }
    }

    private OrderBookLoader loader(Scripted esi, Instant now) {
        return new OrderBookLoader(esi, prices, new PriceStatistics(statistics, () -> Set.of(MINERAL)),
                Clock.fixed(now, ZoneOffset.UTC), hub, 4, SHUTDOWN_WAIT);
    }

    private static MarketOrder order(long id, TypeId type, boolean buy, String price, long volume) {
        return new MarketOrder(id, type.value(), 60003760L, buy, new BigDecimal(price), volume);
    }

    private static EsiResult<List<MarketOrder>> book(MarketOrder... orders) {
        return EsiResult.updated(List.of(orders), NOON.plusSeconds(300));
    }

    private Map<TypeId, SnapshotPrice> stored() {
        return prices.pricesOf(hub.regionId(), List.of(MINERAL, SHIP, ELSEWHERE));
    }

    @Test
    void storesTheSamePricesTheRuleForSingleItemsGivesAndOnlyFromTheHubsStation() {
        var orders = List.of(
                order(9_700_101, MINERAL, false, "5.00", 10), order(9_700_102, MINERAL, false, "6.00", 990),
                order(9_700_103, MINERAL, true, "4.00", 1), order(9_700_104, MINERAL, true, "3.00", 999),
                order(9_700_105, SHIP, false, "1000000.00", 2),
                new MarketOrder(9_700_106, ELSEWHERE.value(), 60008494L, false, BigDecimal.ONE, 5),
                new MarketOrder(9_700_107, SHIP.value(), 60008494L, false, BigDecimal.ONE, 5000));
        var esi = new Scripted().answer(EsiResult.updated(orders, NOON.plusSeconds(300)));

        assertThat(loader(esi, NOON).load()).isTrue();

        for (var type : List.of(MINERAL, SHIP)) {
            orderRepository.replace(type, orders.stream()
                    .filter(order -> order.typeId() == type.value() && order.locationId() == 60003760L).toList(), NOON);
        }
        var single = PriceQuoting.quotes(List.of(MINERAL, SHIP), orderRepository);
        assertThat(stored()).containsOnlyKeys(MINERAL, SHIP);
        for (var type : List.of(MINERAL, SHIP)) {
            assertThat(stored().get(type)).isEqualTo(new SnapshotPrice(single.get(type).sell(), single.get(type).buy()));
        }
        // 5% of 1,000 units on each side: 10 at 5.00 and 40 at 6.00; 1 at 4.00 and 49 at 3.00
        assertThat(stored().get(MINERAL)).isEqualTo(new SnapshotPrice(new BigDecimal("5.80"), new BigDecimal("3.02")));
        assertThat(stored().get(SHIP).buy()).isNull();
        assertThat(prices.asOf(hub.regionId())).contains(NOON);
    }

    /**
     * The sell orders of Simple Asteroid Mining Crystal Type B I in The Forge as ESI gave them on 2026-12-04 (Last-Modified 01:37:57
     * UTC): three asks at Jita 4-4, one of them changed minutes before, and stock elsewhere at a fiftieth of the price.
     */
    @Test
    void storesTheSellDepthTheRegionsOtherSellOrdersGive() {
        var crystal = MINERAL.value();
        var esi = new Scripted().answer(book(
                new MarketOrder(1, crystal, 60003760L, false, new BigDecimal("6865000.00"), 153, Instant.parse("2026-12-04T01:35:16Z")),
                new MarketOrder(2, crystal, 60003760L, false, new BigDecimal("6868000.00"), 193, Instant.parse("2026-11-17T10:42:33Z")),
                new MarketOrder(3, crystal, 60003760L, false, new BigDecimal("8819000.00"), 125, Instant.parse("2026-11-14T01:01:18Z")),
                new MarketOrder(4, crystal, 60004048L, false, new BigDecimal("140500.00"), 409, Instant.parse("2026-11-15T23:18:57Z")),
                new MarketOrder(5, crystal, 60002281L, false, new BigDecimal("141000.00"), 14, Instant.parse("2026-09-08T05:29:23Z")),
                new MarketOrder(6, crystal, 60012667L, false, new BigDecimal("499000.00"), 10, Instant.parse("2026-11-15T18:52:02Z")),
                // a buy order elsewhere is neither price nor depth
                new MarketOrder(7, crystal, 60004048L, true, new BigDecimal("9000000.00"), 50, Instant.parse("2026-12-04T01:00:00Z"))));

        loader(esi, NOON).load();

        // 5% of 471 units is 23.55, all from the cheapest ask, so the price is that ask and only it sets the price
        assertThat(stored().get(MINERAL)).isEqualTo(new SnapshotPrice(new BigDecimal("6865000.00"), null));
        assertThat(prices.depthsOf(hub.regionId(), List.of(MINERAL))).containsEntry(MINERAL,
                new SellDepth(3, Instant.parse("2026-12-04T01:35:16Z"), new BigDecimal("140500.00"), 433L));
    }

    @Test
    void anItemWithNoSellOrderAtTheHubHasNoSellPriceAgeAndNoUnitsBelowIt() {
        var esi = new Scripted().answer(book(order(1, SHIP, true, "100.00", 5),
                new MarketOrder(2, SHIP.value(), 60008494L, false, new BigDecimal("120.00"), 7, NOON)));

        loader(esi, NOON).load();

        assertThat(prices.depthsOf(hub.regionId(), List.of(SHIP)))
                .containsEntry(SHIP, new SellDepth(0, null, new BigDecimal("120.00"), null));
    }

    @Test
    void pricesStoredWithoutDepthHaveNone() {
        prices.replace(hub.regionId(), Map.of(SHIP, new SnapshotPrice(BigDecimal.TEN, null)), NOON);

        assertThat(prices.depthsOf(hub.regionId(), List.of(SHIP))).isEmpty();
    }

    @Test
    void replacesTheRegionsPricesAndLeavesOtherRegionsAlone() {
        var other = hub.regionId() + 500_000;
        prices.replace(other, Map.of(ELSEWHERE, new SnapshotPrice(BigDecimal.TEN, null)), NOON);
        var esi = new Scripted()
                .answer(book(order(1, MINERAL, false, "5.00", 10), order(2, SHIP, false, "9.00", 10)))
                .answer(book(order(3, SHIP, false, "8.00", 10)));

        loader(esi, NOON).load();
        loader(esi, NOON.plusSeconds(1800)).load();

        assertThat(stored()).containsOnlyKeys(SHIP);
        assertThat(stored().get(SHIP).sell()).isEqualByComparingTo("8.00");
        assertThat(prices.asOf(hub.regionId())).contains(NOON.plusSeconds(1800));
        assertThat(prices.pricesOf(other, List.of(ELSEWHERE))).containsOnlyKeys(ELSEWHERE);
        assertThat(prices.asOf(other)).contains(NOON);
    }

    @Test
    void confirmsTheStoredPricesWhenEsiSaysTheBookIsUnchanged() {
        var esi = new Scripted().answer(book(order(1, MINERAL, false, "5.00", 10)))
                .answer(EsiResult.unchanged(NOON.plusSeconds(600)));

        loader(esi, NOON).load();
        loader(esi, NOON.plusSeconds(200)).load();

        assertThat(stored()).containsOnlyKeys(MINERAL);
        assertThat(prices.asOf(hub.regionId())).contains(NOON.plusSeconds(200));
        assertThat(esi.calls).containsExactly("read", "read");
    }

    @Test
    void readsTheWholeBookAgainWhenEsiSaysUnchangedButNothingIsStored() {
        var esi = new Scripted().answer(EsiResult.unchanged(NOON.plusSeconds(300)))
                .answer(book(order(1, MINERAL, false, "5.00", 10)));

        loader(esi, NOON).load();

        assertThat(esi.calls).containsExactly("read", "forget", "read");
        assertThat(stored()).containsOnlyKeys(MINERAL);
    }

    @Test
    void keepsTheStoredPricesAndTheirTimeWhenTheBookCannotBeRead() {
        var esi = new Scripted().answer(book(order(1, MINERAL, false, "5.00", 10)))
                .answer(EsiResult.failed("ESI answered 503"));

        loader(esi, NOON).load();
        loader(esi, NOON.plusSeconds(1800)).load();

        assertThat(stored()).containsOnlyKeys(MINERAL);
        assertThat(prices.asOf(hub.regionId())).contains(NOON);
        assertThat(esi.calls).containsExactly("read", "read");
    }

    @Test
    void readsTheNextCopyOnceWhenTheBookChangedWhileItWasRead() {
        var changed = EsiResult.<List<MarketOrder>>failedUntil("The pages changed while they were being read", NOON);
        var esi = new Scripted().answer(changed).answer(book(order(1, MINERAL, false, "5.00", 10)));

        loader(esi, NOON).load();

        assertThat(esi.calls).containsExactly("read", "read");
        assertThat(stored()).containsOnlyKeys(MINERAL);

        var twice = new Scripted().answer(changed).answer(changed);
        loader(twice, NOON).load();

        assertThat(twice.calls).containsExactly("read", "read");
    }

    /**
     * Seen in production on 2026-11-30: the newer copy had 297 s left when the change was found. Scaled down to 4 s here.
     */
    @Test
    void readsAgainHalfwayToTheExpiryOfTheNewerCopy() {
        var esi = new Scripted()
                .answer(EsiResult.failedUntil("The pages changed", NOON.plusSeconds(4)))
                .answer(book(order(1, MINERAL, false, "5.00", 10)));

        var started = System.nanoTime();
        loader(esi, NOON).load();

        assertThat(Duration.ofNanos(System.nanoTime() - started))
                .isBetween(Duration.ofSeconds(2), Duration.ofMillis(3500));
        assertThat(stored()).containsOnlyKeys(MINERAL);
    }

    @Test
    void keepsASampleOfTrackedItemsFromEachLoadThatBroughtPrices() {
        var esi = new Scripted()
                .answer(book(order(1, MINERAL, false, "5.00", 10), order(2, SHIP, false, "9.00", 10)))
                .answer(EsiResult.unchanged(NOON.plusSeconds(600)))
                .answer(EsiResult.failed("ESI answered 503"));

        loader(esi, NOON).load();
        loader(esi, NOON.plusSeconds(200)).load();
        loader(esi, NOON.plusSeconds(400)).load();

        assertThat(statistics.waiting(hub.regionId(), MINERAL)).isEqualTo(1);
        assertThat(statistics.waiting(hub.regionId(), SHIP)).isZero();
    }

    @Test
    void sumsUpAFinishedDayAfterALoadEvenOneThatBroughtNothing() {
        var esi = new Scripted().answer(book(order(1, MINERAL, false, "5.00", 10)))
                .answer(EsiResult.failed("ESI answered 503"));

        loader(esi, NOON).load();
        loader(esi, NOON.plus(Duration.ofDays(1))).load();

        assertThat(statistics.waiting(hub.regionId(), MINERAL)).isZero();
        assertThat(statistics.days(hub.regionId(), MINERAL)).hasSize(1);
    }

    @Test
    void forgetsTheCopyWhenItsPricesCouldNotBeStored() {
        // more digits than the column holds
        var esi = new Scripted().answer(book(order(1, MINERAL, false, "1000000000000000000000.00", 10)));

        assertThatThrownBy(() -> loader(esi, NOON).load()).isInstanceOf(RuntimeException.class);

        assertThat(esi.calls).containsExactly("read", "forget");
        assertThat(stored()).isEmpty();
    }

    @Test
    void runsOneAtATimeAndStoppingEndsAWaitForTheNextCopyAtOnce() throws Exception {
        var waiting = new CountDownLatch(1);
        var esi = new Scripted();
        esi.answers.add(() -> {
            waiting.countDown();
            return EsiResult.failedUntil("The pages changed", NOON.plusSeconds(300));
        });
        var loader = loader(esi, NOON);
        var run = Thread.ofVirtual().start(loader::load);
        assertThat(waiting.await(10, TimeUnit.SECONDS)).isTrue();

        assertThat(loader.load()).isFalse();

        var started = System.nanoTime();
        loader.stop();
        run.join(Duration.ofSeconds(5));

        assertThat(run.isAlive()).isFalse();
        assertThat(Duration.ofNanos(System.nanoTime() - started)).isLessThan(Duration.ofSeconds(5));
        assertThat(esi.calls).containsExactly("read");
        assertThat(loader.load()).isFalse();
    }

    @Test
    void aReadCutShortBecauseTheApplicationIsStoppingIsNotAnEsiFailure(CapturedOutput output) throws Exception {
        var current = new AtomicReference<OrderBookLoader>();
        var stopper = new AtomicReference<Thread>();
        var esi = new Scripted() {
            @Override
            public EsiResult<List<MarketOrder>> regionMarketOrders(
                    int regionId, Predicate<MarketOrder> keep, int atOnce, BooleanSupplier stop) {
                // the application stops while the pages are being read, and the client gives up as it does then
                stopper.set(Thread.ofVirtual().start(() -> current.get().stop()));
                while (!stop.getAsBoolean()) {
                    Thread.onSpinWait();
                }
                return EsiResult.failed("Reading markets/10000002/orders?order_type=all was stopped");
            }
        };
        current.set(loader(esi, NOON));

        current.get().load();
        stopper.get().join(Duration.ofSeconds(5));

        assertThat(esiFailures(output)).isEmpty();
        assertThat(output.getOut()).contains("Order book loading stopped after", ": the application is stopping");
    }

    @Test
    void eachLoadHasARunIdOfItsOwn() {
        var esi = new Scripted().answer(EsiResult.failed("ESI answered 500")).answer(EsiResult.failed("ESI answered 500"));
        var loader = loader(esi, NOON);

        loader.load();
        loader.load();

        assertThat(esi.runs).hasSize(2).doesNotHaveDuplicates()
                .allSatisfy(run -> assertThat(run).matches("order-book [0-9a-f]{8}"));
    }

    @Test
    void aLoadEsiDidNotAnswerIsWarnedAbout(CapturedOutput output) {
        loader(new Scripted().answer(EsiResult.failed("ESI answered 503")), NOON).load();

        assertThat(esiFailures(output)).singleElement().asString().contains("(order book): ESI answered 503");
    }
}
