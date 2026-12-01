package com.eveassist.esi.internal;

import org.slf4j.LoggerFactory;
import com.eveassist.logging.LogContext;
import ch.qos.logback.core.AppenderBase;
import ch.qos.logback.classic.spi.ILoggingEvent;
import ch.qos.logback.classic.Logger;
import static org.assertj.core.api.Assertions.assertThat;

import com.eveassist.esi.EsiResult;
import com.eveassist.esi.MarketOrder;
import com.sun.net.httpserver.HttpServer;
import java.net.InetSocketAddress;
import java.time.Duration;
import java.time.Instant;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.Executors;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.function.IntFunction;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.springframework.boot.test.system.CapturedOutput;
import org.springframework.boot.test.system.OutputCaptureExtension;
import org.springframework.web.client.RestClient;

/** Reading a region's whole order book, against a real HTTP server because the pages are read at the same time. */
@ExtendWith(OutputCaptureExtension.class)
class HttpEsiClientRegionOrdersTest {

    private static final long JITA_4_4 = 60003760L;
    private static final String FIRST_COPY = "Sun, 29 Nov 2026 12:00:00 GMT";
    private static final String NEXT_COPY = "Sun, 29 Nov 2026 12:05:00 GMT";

    /** What the server answers for a page: its status, and the times it sends. */
    private record Answer(int status, String lastModified, String expires) {
    }

    private final TestClock clock = new TestClock(Instant.parse("2026-11-29T12:01:00Z"));
    private final List<String> asked = new CopyOnWriteArrayList<>();
    private final List<String> conditions = new CopyOnWriteArrayList<>();
    private final AtomicInteger inFlight = new AtomicInteger();
    private final AtomicInteger mostInFlight = new AtomicInteger();
    private final Map<String, EsiCache.Entry> stored = new ConcurrentHashMap<>();
    private volatile int pages = 12;
    private volatile IntFunction<Answer> answers = page -> new Answer(200, FIRST_COPY, "Sun, 29 Nov 2026 12:05:00 GMT");
    private HttpServer server;
    private HttpEsiClient client;

    @BeforeEach
    void start() throws Exception {
        server = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
        server.setExecutor(Executors.newCachedThreadPool());
        server.createContext("/", exchange -> {
            var query = exchange.getRequestURI().getQuery();
            asked.add(exchange.getRequestURI().getPath() + "?" + query);
            var condition = exchange.getRequestHeaders().getFirst("If-None-Match");
            if (condition != null) {
                conditions.add(condition);
            }
            mostInFlight.accumulateAndGet(inFlight.incrementAndGet(), Math::max);
            try {
                Thread.sleep(30);
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
            }
            int page = Integer.parseInt(query.substring(query.lastIndexOf('=') + 1));
            var answer = answers.apply(page);
            inFlight.decrementAndGet();
            var headers = exchange.getResponseHeaders();
            headers.add("Content-Type", "application/json");
            headers.add("Expires", answer.expires());
            headers.add("Last-Modified", answer.lastModified());
            headers.add("ETag", "\"page" + page + "\"");
            headers.add("X-Pages", Integer.toString(pages));
            // one order at Jita 4-4 and one elsewhere on each page
            var body = ("[{\"order_id\":%d,\"type_id\":34,\"location_id\":%d,\"is_buy_order\":false,\"price\":5.25,\"volume_remain\":10},"
                    + "{\"order_id\":%d,\"type_id\":34,\"location_id\":60008494,\"is_buy_order\":false,\"price\":1.00,\"volume_remain\":10}]")
                    .formatted(page * 10L, JITA_4_4, page * 10L + 1).getBytes();
            if (answer.status() == 200) {
                exchange.sendResponseHeaders(200, body.length);
                exchange.getResponseBody().write(body);
            } else {
                exchange.sendResponseHeaders(answer.status(), -1);
            }
            exchange.close();
        });
        server.start();
        var properties = new EsiProperties("http://127.0.0.1:" + server.getAddress().getPort(), "", "2026-08-18", 8);
        client = new HttpEsiClient(RestClient.builder(), properties, new EsiCache() {
            @Override
            public Optional<Entry> find(String key) {
                return Optional.ofNullable(stored.get(key));
            }

            @Override
            public void save(String key, Entry entry, Instant fetchedAt) {
                stored.put(key, entry);
            }

            @Override
            public void forget(String key) {
                stored.remove(key);
            }

            @Override
            public void forgetPrefix(String keyPrefix) {
                stored.keySet().removeIf(key -> key.startsWith(keyPrefix));
            }
        }, new EsiLimiter(clock, millis -> { }), clock);
    }

    @AfterEach
    void stop() {
        server.stop(0);
    }

    private EsiResult<List<MarketOrder>> read() {
        return client.regionMarketOrders(10000002, order -> order.locationId() == JITA_4_4, 4, () -> false);
    }

    @Test
    void readsEveryPageSeveralAtATimeAndKeepsOnlyTheOrdersAsked() {
        var result = read();

        assertThat(result.outcome()).isEqualTo(EsiResult.Outcome.UPDATED);
        assertThat(result.data()).extracting(MarketOrder::orderId)
                .containsExactly(10L, 20L, 30L, 40L, 50L, 60L, 70L, 80L, 90L, 100L, 110L, 120L);
        assertThat(result.expires()).isEqualTo(Instant.parse("2026-11-29T12:05:00Z"));
        assertThat(asked).hasSize(12).allMatch(uri -> uri.startsWith("/markets/10000002/orders?order_type=all&page="));
        assertThat(mostInFlight.get()).isEqualTo(4);
    }

    @Test
    void failsWithTheNewCopysExpiryWhenThePagesChangedWhileTheyWereRead() {
        answers = page -> page < 6
                ? new Answer(200, FIRST_COPY, "Sun, 29 Nov 2026 12:05:00 GMT")
                : new Answer(200, NEXT_COPY, "Sun, 29 Nov 2026 12:10:00 GMT");

        var result = read();

        assertThat(result.outcome()).isEqualTo(EsiResult.Outcome.FAILED);
        assertThat(result.problem()).contains("changed while");
        assertThat(result.expires()).isEqualTo(Instant.parse("2026-11-29T12:10:00Z"));
        assertThat(stored).isEmpty();
    }

    @Test
    void logsBothCopiesTimesWhenThePagesChanged(CapturedOutput output) {
        answers = page -> page < 6
                ? new Answer(200, FIRST_COPY, "Sun, 29 Nov 2026 12:05:00 GMT")
                : new Answer(200, NEXT_COPY, "Sun, 29 Nov 2026 12:10:00 GMT");

        read();

        assertThat(output.getOut().lines().filter(line -> line.contains("changed: page"))).singleElement().asString()
                .containsPattern("page ([6-9]) of 12 differed, \\d+ ms after the read began")
                .contains("Page 1: Last-Modified 2026-11-29T12:00:00Z, Expires 2026-11-29T12:05:00Z")
                .contains("Last-Modified 2026-11-29T12:05:00Z, Expires 2026-11-29T12:10:00Z, rate limit tokens left");
    }

    @Test
    void warnsAboutAServerErrorWithThePathAndNoIds(CapturedOutput output) {
        answers = page -> new Answer(page == 3 ? 504 : 200, FIRST_COPY, "Sun, 29 Nov 2026 12:05:00 GMT");

        read();

        assertThat(output).contains("ESI server error 504 for /markets/{id}/orders: group market-order");
    }

    @Test
    void failsWithNoExpiryAndStopsAskingWhenAPageFails() {
        pages = 200;
        answers = page -> new Answer(page == 3 ? 500 : 200, FIRST_COPY, "Sun, 29 Nov 2026 12:05:00 GMT");

        var result = read();

        assertThat(result.outcome()).isEqualTo(EsiResult.Outcome.FAILED);
        assertThat(result.problem()).contains("500");
        assertThat(result.expires()).isNull();
        assertThat(asked.size()).isLessThan(20);
        assertThat(stored).isEmpty();
    }

    @Test
    void stopsAskingWhenToldToStop() {
        pages = 200;

        var result = client.regionMarketOrders(10000002, order -> true, 4, () -> asked.size() >= 8);

        assertThat(result.outcome()).isEqualTo(EsiResult.Outcome.FAILED);
        assertThat(asked.size()).isLessThan(20);
        assertThat(stored).isEmpty();
    }

    @Test
    void asksNothingBeforeTheCopyExpiresAndThenAsksWithTheETag() {
        read();
        asked.clear();

        assertThat(read().outcome()).isEqualTo(EsiResult.Outcome.UNCHANGED);
        assertThat(asked).isEmpty();

        clock.advance(Duration.ofMinutes(6));
        answers = page -> new Answer(304, FIRST_COPY, "Sun, 29 Nov 2026 12:12:00 GMT");

        var result = read();

        assertThat(result.outcome()).isEqualTo(EsiResult.Outcome.UNCHANGED);
        assertThat(result.expires()).isEqualTo(Instant.parse("2026-11-29T12:12:00Z"));
        assertThat(asked).hasSize(1);
        assertThat(conditions).containsExactly("\"page1\"");
    }

    @Test
    void asksForTheWholeBookAgainOnceItIsForgottenAndKeepsWhatItKnowsAboutSingleItems() {
        read();
        stored.put("markets/10000002/orders?type_id=34", new EsiCache.Entry("\"x\"", null, clock.instant()));
        asked.clear();

        client.forgetRegionMarketOrders(10000002);

        assertThat(stored.keySet()).containsExactly("markets/10000002/orders?type_id=34");
        assertThat(read().outcome()).isEqualTo(EsiResult.Outcome.UPDATED);
        assertThat(asked).hasSize(12);
    }

    @Test
    void aWarningFromAPageReadOnAnotherThreadCarriesTheRunOfTheCaller() {
        answers = page -> new Answer(page == 3 ? 429 : 200, FIRST_COPY, "Sun, 29 Nov 2026 12:05:00 GMT");
        var warnings = new CopyOnWriteArrayList<Map<String, String>>();
        // the context has to be copied while the line is written, on the thread that writes it
        var appender = new AppenderBase<ILoggingEvent>() {
            @Override
            protected void append(ILoggingEvent event) {
                if (event.getFormattedMessage().startsWith("ESI rate limited")) {
                    warnings.add(Map.copyOf(event.getMDCPropertyMap()));
                }
            }
        };
        var logger = (Logger) LoggerFactory.getLogger(EsiLimiter.class);
        appender.start();
        logger.addAppender(appender);

        try (var ignored = LogContext.startRun(LogContext.Task.ORDER_BOOK)) {
            read();
        } finally {
            logger.detachAppender(appender);
        }

        assertThat(warnings).singleElement().satisfies(context -> {
            assertThat(context).containsEntry("task", "order-book");
            assertThat(context.get("runId")).matches("[0-9a-f]{8}");
        });
    }
}
