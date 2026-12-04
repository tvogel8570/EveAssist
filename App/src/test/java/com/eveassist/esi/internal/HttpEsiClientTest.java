package com.eveassist.esi.internal;

import java.math.BigDecimal;
import java.time.LocalDate;
import com.eveassist.esi.MarketHistoryDay;
import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.header;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.requestTo;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withServerError;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withStatus;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withSuccess;

import com.eveassist.esi.EsiResult;
import java.time.Duration;
import java.time.Instant;
import java.util.HashMap;
import java.util.Map;
import java.util.Optional;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.test.web.client.MockRestServiceServer;
import org.springframework.test.web.client.response.DefaultResponseCreator;
import org.springframework.web.client.RestClient;

class HttpEsiClientTest {

    private static final String PAGE_1 = "https://esi.test/markets/10000002/orders?type_id=34&page=1";
    private static final String PAGE_2 = "https://esi.test/markets/10000002/orders?type_id=34&page=2";
    private static final String ORDERS = """
            [{"duration":90,"is_buy_order":false,"issued":"2026-11-01T00:00:00Z","location_id":60003760,
              "min_volume":1,"order_id":1,"price":5.25,"range":"region","system_id":30000142,"type_id":34,
              "volume_remain":1000,"volume_total":2000},
             {"duration":90,"is_buy_order":true,"issued":"2026-11-01T00:00:00Z","location_id":60003760,
              "min_volume":1,"order_id":2,"price":4.75,"range":"station","system_id":30000142,"type_id":34,
              "volume_remain":500,"volume_total":500}]
            """;

    private final TestClock clock = new TestClock(Instant.parse("2026-11-08T21:00:00Z"));
    private final Map<String, EsiCache.Entry> stored = new HashMap<>();
    private final EsiCache cache = new EsiCache() {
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
    };
    private MockRestServiceServer esi;
    private HttpEsiClient client;

    @BeforeEach
    void setUp() {
        var builder = RestClient.builder();
        esi = MockRestServiceServer.bindTo(builder).build();
        var properties = new EsiProperties("https://esi.test", "dev@example.com", "2026-08-18", 8);
        client = new HttpEsiClient(builder, properties, cache, new EsiLimiter(clock, millis -> { }), clock);
    }

    @Test
    void readsOrdersAndSendsTheRequiredHeaders() {
        esi.expect(requestTo(PAGE_1))
                .andExpect(header("User-Agent", "EveAssist/dev (dev@example.com; +https://github.com/tvogel8570/EveAssist)"))
                .andExpect(header("X-Compatibility-Date", "2026-08-18"))
                .andRespond(page(ORDERS, "\"abc\"", "Sun, 08 Nov 2026 21:05:00 GMT", "Sun, 08 Nov 2026 21:00:00 GMT"));

        var result = client.marketOrders(10000002, 34);

        assertThat(result.outcome()).isEqualTo(EsiResult.Outcome.UPDATED);
        assertThat(result.expires()).isEqualTo(Instant.parse("2026-11-08T21:05:00Z"));
        assertThat(result.data()).hasSize(2);
        assertThat(result.data().getFirst().price()).isEqualByComparingTo("5.25");
        assertThat(result.data().getFirst().buy()).isFalse();
        assertThat(result.data().get(1).buy()).isTrue();
        assertThat(result.data().getFirst().locationId()).isEqualTo(60003760L);
        assertThat(result.data().getFirst().issued()).isEqualTo(Instant.parse("2026-11-01T00:00:00Z"));
        assertThat(stored.values()).singleElement().satisfies(entry -> assertThat(entry.etag()).isEqualTo("\"abc\""));
        esi.verify();
    }

    @Test
    void doesNotCallAgainBeforeTheCopyExpires() {
        esi.expect(requestTo(PAGE_1))
                .andRespond(page(ORDERS, "\"abc\"", "Sun, 08 Nov 2026 21:05:00 GMT", "Sun, 08 Nov 2026 21:00:00 GMT"));
        client.marketOrders(10000002, 34);

        clock.advance(Duration.ofMinutes(4));
        var again = client.marketOrders(10000002, 34);

        assertThat(again.outcome()).isEqualTo(EsiResult.Outcome.UNCHANGED);
        esi.verify();
    }

    @Test
    void asksWithTheETagAfterExpiryAndTakesA304AsUnchanged() {
        esi.expect(requestTo(PAGE_1))
                .andRespond(page(ORDERS, "\"abc\"", "Sun, 08 Nov 2026 21:05:00 GMT", "Sun, 08 Nov 2026 21:00:00 GMT"));
        client.marketOrders(10000002, 34);
        clock.advance(Duration.ofMinutes(6));
        esi.verify();
        esi.reset();

        esi.expect(requestTo(PAGE_1)).andExpect(header("If-None-Match", "\"abc\""))
                .andRespond(withStatus(HttpStatus.NOT_MODIFIED).header("Expires", "Sun, 08 Nov 2026 21:11:00 GMT"));
        var result = client.marketOrders(10000002, 34);

        assertThat(result.outcome()).isEqualTo(EsiResult.Outcome.UNCHANGED);
        assertThat(result.expires()).isEqualTo(Instant.parse("2026-11-08T21:11:00Z"));
        assertThat(stored.values()).singleElement().satisfies(entry -> {
            assertThat(entry.etag()).isEqualTo("\"abc\"");
            assertThat(entry.expires()).isEqualTo(Instant.parse("2026-11-08T21:11:00Z"));
        });
        esi.verify();
    }

    @Test
    void joinsPagesThatShareALastModified() {
        esi.expect(requestTo(PAGE_1)).andRespond(page(ORDERS, "\"p1\"", "Sun, 08 Nov 2026 21:05:00 GMT",
                "Sun, 08 Nov 2026 21:00:00 GMT").header("X-Pages", "2"));
        esi.expect(requestTo(PAGE_2)).andRespond(page(ORDERS, "\"p2\"", "Sun, 08 Nov 2026 21:05:00 GMT",
                "Sun, 08 Nov 2026 21:00:00 GMT").header("X-Pages", "2"));

        var result = client.marketOrders(10000002, 34);

        assertThat(result.outcome()).isEqualTo(EsiResult.Outcome.UPDATED);
        assertThat(result.data()).hasSize(4);
        esi.verify();
    }

    @Test
    void readsThePagesAgainOnceWhenTheyChangedWhileReading() {
        esi.expect(requestTo(PAGE_1)).andRespond(page(ORDERS, "\"p1\"", "Sun, 08 Nov 2026 21:05:00 GMT",
                "Sun, 08 Nov 2026 21:00:00 GMT").header("X-Pages", "2"));
        esi.expect(requestTo(PAGE_2)).andRespond(page(ORDERS, "\"p2\"", "Sun, 08 Nov 2026 21:06:00 GMT",
                "Sun, 08 Nov 2026 21:01:00 GMT").header("X-Pages", "2"));
        esi.expect(requestTo(PAGE_1)).andRespond(page(ORDERS, "\"p1\"", "Sun, 08 Nov 2026 21:06:00 GMT",
                "Sun, 08 Nov 2026 21:01:00 GMT").header("X-Pages", "2"));
        esi.expect(requestTo(PAGE_2)).andRespond(page(ORDERS, "\"p2\"", "Sun, 08 Nov 2026 21:06:00 GMT",
                "Sun, 08 Nov 2026 21:01:00 GMT").header("X-Pages", "2"));

        var result = client.marketOrders(10000002, 34);

        assertThat(result.outcome()).isEqualTo(EsiResult.Outcome.UPDATED);
        assertThat(result.data()).hasSize(4);
        esi.verify();
    }

    @Test
    void failsWhenThePagesChangeAgainOnTheSecondRead() {
        for (int read = 0; read < 2; read++) {
            esi.expect(requestTo(PAGE_1)).andRespond(page(ORDERS, "\"p1\"", "Sun, 08 Nov 2026 21:05:00 GMT",
                    "Sun, 08 Nov 2026 21:00:00 GMT").header("X-Pages", "2"));
            esi.expect(requestTo(PAGE_2)).andRespond(page(ORDERS, "\"p2\"", "Sun, 08 Nov 2026 21:06:00 GMT",
                    "Sun, 08 Nov 2026 21:01:00 GMT").header("X-Pages", "2"));
        }

        var result = client.marketOrders(10000002, 34);

        assertThat(result.outcome()).isEqualTo(EsiResult.Outcome.FAILED);
        assertThat(stored).isEmpty();
        esi.verify();
    }

    @Test
    void stopsCallingAfterA429WithALongRetryAfter() {
        esi.expect(requestTo(PAGE_1)).andRespond(withStatus(HttpStatus.TOO_MANY_REQUESTS).header("Retry-After", "60"));

        var first = client.marketOrders(10000002, 34);
        var second = client.marketOrders(10000002, 35);

        assertThat(first.outcome()).isEqualTo(EsiResult.Outcome.FAILED);
        assertThat(second.outcome()).isEqualTo(EsiResult.Outcome.FAILED);
        assertThat(second.problem()).contains("throttling");
        esi.verify();
    }

    @Test
    void reportsAServerErrorWithoutRetryingOrCaching() {
        esi.expect(requestTo(PAGE_1)).andRespond(withServerError());

        var result = client.marketOrders(10000002, 34);

        assertThat(result.outcome()).isEqualTo(EsiResult.Outcome.FAILED);
        assertThat(result.problem()).contains("500");
        assertThat(stored).isEmpty();
        esi.verify();
    }

    @Test
    void fallsBackToMaxAgeWhenThereIsNoExpiresHeader() {
        esi.expect(requestTo(PAGE_1)).andRespond(withSuccess(ORDERS, MediaType.APPLICATION_JSON)
                .header("Cache-Control", "public, max-age=120").header("ETag", "\"abc\""));

        var result = client.marketOrders(10000002, 34);

        assertThat(result.expires()).isEqualTo(Instant.parse("2026-11-08T21:02:00Z"));
    }

    private static final String PRICES_URL = "https://esi.test/markets/prices";
    /** Rows as ESI sends them: full-precision doubles, one with no average, one with none of either, and a real adjusted 0. */
    private static final String PRICES = """
            [{"adjusted_price":2.9139375060564285,"average_price":2.78,"type_id":34},
             {"adjusted_price":0,"average_price":0.5,"type_id":35},
             {"adjusted_price":627.279129884147,"type_id":38},
             {"type_id":40}]
            """;

    @Test
    void readsTheMarketPricesWithoutAPageParameterAndKeepsTheirPrecision() {
        esi.expect(requestTo(PRICES_URL))
                .andExpect(header("X-Compatibility-Date", "2026-08-18"))
                .andRespond(page(PRICES, "\"p1\"", "Sun, 08 Nov 2026 22:00:00 GMT", "Sun, 08 Nov 2026 21:00:00 GMT"));

        var result = client.marketPrices();

        assertThat(result.outcome()).isEqualTo(EsiResult.Outcome.UPDATED);
        assertThat(result.expires()).isEqualTo(Instant.parse("2026-11-08T22:00:00Z"));
        // ESI's Last-Modified is the data's own age, and is carried out beside the expiry
        assertThat(result.lastModified()).isEqualTo(Instant.parse("2026-11-08T21:00:00Z"));
        assertThat(result.data()).hasSize(4);
        // the digits are kept as ESI sent them, because the game's item value matches them to the ISK
        assertThat(result.data().getFirst().adjustedPrice()).isEqualTo(new java.math.BigDecimal("2.9139375060564285"));
        assertThat(result.data().getFirst().averagePrice()).isEqualByComparingTo("2.78");
        // an adjusted price of 0 is a value, a field that is missing is null
        assertThat(result.data().get(1).adjustedPrice()).isEqualByComparingTo("0");
        assertThat(result.data().get(2).averagePrice()).isNull();
        assertThat(result.data().get(3).adjustedPrice()).isNull();
        assertThat(result.data().get(3).typeId()).isEqualTo(40);
        esi.verify();
    }

    @Test
    void marketPricesAreNotAskedForAgainBeforeTheyExpireAndAreAskedWithTheETagAfterwards() {
        esi.expect(requestTo(PRICES_URL))
                .andRespond(page(PRICES, "\"p1\"", "Sun, 08 Nov 2026 22:00:00 GMT", "Sun, 08 Nov 2026 21:00:00 GMT"));
        client.marketPrices();

        clock.advance(Duration.ofMinutes(59));
        var fromTheStoredCopy = client.marketPrices();
        assertThat(fromTheStoredCopy.outcome()).isEqualTo(EsiResult.Outcome.UNCHANGED);
        // answered without a call, and still says when ESI's copy last changed
        assertThat(fromTheStoredCopy.lastModified()).isEqualTo(Instant.parse("2026-11-08T21:00:00Z"));
        clock.advance(Duration.ofMinutes(2));
        esi.verify();
        esi.reset();

        esi.expect(requestTo(PRICES_URL)).andExpect(header("If-None-Match", "\"p1\""))
                .andRespond(withStatus(HttpStatus.NOT_MODIFIED).header("Expires", "Sun, 08 Nov 2026 23:00:00 GMT"));
        var again = client.marketPrices();

        assertThat(again.outcome()).isEqualTo(EsiResult.Outcome.UNCHANGED);
        assertThat(again.expires()).isEqualTo(Instant.parse("2026-11-08T23:00:00Z"));
        // this 304 sent no Last-Modified, so the stored one stands
        assertThat(again.lastModified()).isEqualTo(Instant.parse("2026-11-08T21:00:00Z"));
        esi.verify();
    }

    @Test
    void aNotModifiedAnswerThatSaysWhenTheDataChangedIsBelieved() {
        esi.expect(requestTo(PRICES_URL))
                .andRespond(page(PRICES, "\"p1\"", "Sun, 08 Nov 2026 22:00:00 GMT", "Sun, 08 Nov 2026 21:00:00 GMT"));
        client.marketPrices();
        clock.advance(Duration.ofMinutes(61));
        esi.verify();
        esi.reset();

        esi.expect(requestTo(PRICES_URL))
                .andRespond(withStatus(HttpStatus.NOT_MODIFIED).header("Expires", "Sun, 08 Nov 2026 23:00:00 GMT")
                        .header("Last-Modified", "Sun, 08 Nov 2026 22:30:00 GMT"));

        assertThat(client.marketPrices().lastModified()).isEqualTo(Instant.parse("2026-11-08T22:30:00Z"));
    }

    @Test
    void marketPricesFailWithoutBeingCachedWhenEsiAnswersAnError() {
        esi.expect(requestTo(PRICES_URL)).andRespond(withServerError());

        var result = client.marketPrices();

        assertThat(result.outcome()).isEqualTo(EsiResult.Outcome.FAILED);
        assertThat(stored).isEmpty();
    }

    @Test
    void readsAnItemsMarketHistoryWithoutAPageParameterAndAsksWithItsETagAfterItExpires() {
        var history = "https://esi.test/markets/10000002/history?type_id=587";
        var body = """
                [{"average":219358.38,"date":"2026-11-27","highest":277300.0,"lowest":208000.0,"order_count":82,"volume":115},
                 {"average":5.125,"date":"2026-11-28","highest":6,"lowest":5,"order_count":1,"volume":3000000000}]
                """;
        esi.expect(requestTo(history)).andRespond(page(body, "\"h\"", "Mon, 09 Nov 2026 11:05:00 GMT",
                "Sun, 08 Nov 2026 11:05:00 GMT"));

        var result = client.marketHistory(10000002, 587);
        var beforeItExpires = client.marketHistory(10000002, 587);

        assertThat(result.outcome()).isEqualTo(EsiResult.Outcome.UPDATED);
        assertThat(beforeItExpires.outcome()).isEqualTo(EsiResult.Outcome.UNCHANGED);
        assertThat(result.data()).containsExactly(
                new MarketHistoryDay(LocalDate.parse("2026-11-27"), new BigDecimal("219358.38"), new BigDecimal("277300.0"),
                        new BigDecimal("208000.0"), 115, 82),
                new MarketHistoryDay(LocalDate.parse("2026-11-28"), new BigDecimal("5.125"), new BigDecimal("6"),
                        new BigDecimal("5"), 3_000_000_000L, 1));
        esi.verify();
        esi.reset();
        clock.advance(Duration.ofDays(1));
        esi.expect(requestTo(history)).andExpect(header("If-None-Match", "\"h\""))
                .andRespond(withStatus(HttpStatus.NOT_MODIFIED).header("Expires", "Tue, 10 Nov 2026 11:05:00 GMT"));

        assertThat(client.marketHistory(10000002, 587).outcome()).isEqualTo(EsiResult.Outcome.UNCHANGED);
        esi.verify();
    }

    @Test
    void forgettingOneItemsHistoryKeepsWhatIsKnownAboutOtherItems() {
        var entry = new EsiCache.Entry("\"x\"", null, clock.instant());
        stored.put("markets/10000002/history?type_id=34", entry);
        stored.put("markets/10000002/history?type_id=340", entry);

        client.forgetMarketHistory(10000002, 34);

        assertThat(stored.keySet()).containsExactly("markets/10000002/history?type_id=340");
    }

    @Test
    void anItemsHistoryAnswerSaysWhatEsiReportedWasLeftOfItsErrorLimit() {
        var url = "https://esi.test/markets/10000002/history?type_id=35";
        esi.expect(requestTo(url)).andRespond(page("[]", "\"e\"", "Mon, 09 Nov 2026 11:05:00 GMT",
                "Sun, 08 Nov 2026 11:05:00 GMT").header("X-Esi-Error-Limit-Remain", "99"));
        assertThat(client.marketHistory(10000002, 35).errorsLeft()).isEqualTo(99);

        clock.advance(Duration.ofDays(1));
        esi.reset();
        esi.expect(requestTo(url)).andRespond(withStatus(HttpStatus.NOT_MODIFIED)
                .header("Expires", "Tue, 10 Nov 2026 11:05:00 GMT").header("X-ESI-Error-Limit-Remain", "98"));
        assertThat(client.marketHistory(10000002, 35).errorsLeft()).isEqualTo(98);

        esi.reset();
        esi.expect(requestTo("https://esi.test/markets/10000002/history?type_id=36"))
                .andRespond(withStatus(HttpStatus.INTERNAL_SERVER_ERROR).header("X-ESI-Error-Limit-Remain", "97"));
        var failed = client.marketHistory(10000002, 36);
        assertThat(failed.outcome()).isEqualTo(EsiResult.Outcome.FAILED);
        assertThat(failed.errorsLeft()).isEqualTo(97);
    }

    @Test
    void anItemThatNeverTradedHasAnEmptyHistory() {
        esi.expect(requestTo("https://esi.test/markets/10000002/history?type_id=76375")).andRespond(page("[]", "\"e\"",
                "Mon, 09 Nov 2026 11:05:00 GMT", "Sun, 08 Nov 2026 11:05:00 GMT"));

        var result = client.marketHistory(10000002, 76375);

        assertThat(result.outcome()).isEqualTo(EsiResult.Outcome.UPDATED);
        assertThat(result.data()).isEmpty();
        assertThat(result.errorsLeft()).isNull();
    }

    @Test
    void readsPublicContractsAcrossPages() {
        var body = """
                [{"contract_id":9,"type":"item_exchange","price":1250000.5,"issuer_id":5,"issuer_corporation_id":6,
                  "date_issued":"2026-11-08T10:00:00Z","date_expired":"2026-11-22T10:00:00Z",
                  "start_location_id":60003760,"volume":0.02,"for_corporation":false}]
                """;
        esi.expect(requestTo("https://esi.test/contracts/public/10000002?page=1"))
                .andRespond(page(body, "\"c1\"", "Sun, 08 Nov 2026 21:30:00 GMT", "Sun, 08 Nov 2026 21:00:00 GMT")
                        .header("X-Pages", "2"));
        esi.expect(requestTo("https://esi.test/contracts/public/10000002?page=2"))
                .andRespond(page("[]", "\"c2\"", "Sun, 08 Nov 2026 21:30:00 GMT", "Sun, 08 Nov 2026 21:00:00 GMT"));

        var result = client.publicContracts(10000002);

        assertThat(result.outcome()).isEqualTo(EsiResult.Outcome.UPDATED);
        assertThat(result.data()).singleElement().satisfies(contract -> {
            assertThat(contract.contractId()).isEqualTo(9);
            assertThat(contract.isItemExchange()).isTrue();
            assertThat(contract.price()).isEqualByComparingTo("1250000.5");
            assertThat(contract.startLocationId()).isEqualTo(60003760L);
            assertThat(contract.dateExpired()).isEqualTo(Instant.parse("2026-11-22T10:00:00Z"));
        });
        assertThat(stored).containsKey("contracts/public/10000002");
        esi.verify();
    }

    @Test
    void readsContractItemsWithBlueprintDetailsAndDoesNotCacheThem() {
        var body = """
                [{"record_id":1,"type_id":1000,"quantity":1,"is_included":true,"is_blueprint_copy":true,
                  "material_efficiency":10,"time_efficiency":20,"runs":5},
                 {"record_id":2,"type_id":34,"quantity":100,"is_included":true}]
                """;
        esi.expect(requestTo("https://esi.test/contracts/public/items/9?page=1"))
                .andRespond(page(body, "\"i\"", "Sun, 08 Nov 2026 22:00:00 GMT", "Sun, 08 Nov 2026 21:00:00 GMT"));

        var result = client.publicContractItems(9);

        assertThat(result.data()).hasSize(2);
        assertThat(result.data().getFirst().blueprintCopy()).isTrue();
        assertThat(result.data().getFirst().materialEfficiency()).isEqualTo(10);
        assertThat(result.data().getFirst().runs()).isEqualTo(5);
        assertThat(result.data().get(1).runs()).isNull();
        assertThat(stored).isEmpty();
        esi.verify();
    }

    @Test
    void takesA204ForContractItemsAsAContractThatIsGone() {
        esi.expect(requestTo("https://esi.test/contracts/public/items/9?page=1"))
                .andRespond(withStatus(HttpStatus.NO_CONTENT).header("Expires", "Sun, 08 Nov 2026 22:00:00 GMT"));

        var result = client.publicContractItems(9);

        assertThat(result.outcome()).isEqualTo(EsiResult.Outcome.UPDATED);
        assertThat(result.data()).isEmpty();
        esi.verify();
    }

    @Test
    void takesA403ForContractItemsAsAContractAcceptedByAPlayer() {
        esi.expect(requestTo("https://esi.test/contracts/public/items/9?page=1"))
                .andRespond(withStatus(HttpStatus.FORBIDDEN).contentType(MediaType.APPLICATION_JSON)
                        .body("{\"error\":\"Contract accepted by player, requires authorization\"}"));

        var result = client.publicContractItems(9);

        assertThat(result.outcome()).isEqualTo(EsiResult.Outcome.UPDATED);
        assertThat(result.data()).isEmpty();
    }

    @Test
    void takesA200WithNoBodyForContractItemsAsAContractWithNoLines() {
        // seen on real ESI for contracts that are still in the region's list: 200, content-length 0
        esi.expect(requestTo("https://esi.test/contracts/public/items/9?page=1"))
                .andRespond(withSuccess("", MediaType.APPLICATION_JSON));

        var result = client.publicContractItems(9);

        assertThat(result.outcome()).isEqualTo(EsiResult.Outcome.UPDATED);
        assertThat(result.data()).isEmpty();
    }

    @Test
    void stillFailsOnA403ForOtherRoutes() {
        esi.expect(requestTo(PAGE_1)).andRespond(withStatus(HttpStatus.FORBIDDEN));

        assertThat(client.marketOrders(10000002, 34).outcome()).isEqualTo(EsiResult.Outcome.FAILED);
    }

    private static DefaultResponseCreator page(String body, String etag, String expires, String lastModified) {
        return withSuccess(body, MediaType.APPLICATION_JSON)
                .header("ETag", etag).header("Expires", expires).header("Last-Modified", lastModified);
    }
}
