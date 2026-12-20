package com.eveassist.esi.internal;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.header;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.requestTo;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withStatus;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withSuccess;

import com.eveassist.esi.AccessTokens;
import com.eveassist.esi.EsiResult;
import com.eveassist.esi.TokenGrant;
import java.time.Instant;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.test.web.client.MockRestServiceServer;
import org.springframework.web.client.RestClient;

/** A character's orders and wallet. The answers have the shape ESI's OpenAPI spec gives, with made-up ids. */
class HttpEsiClientMarketTest {

    private static final String URL = "https://esi.test/characters/90000001/";

    /** Hands out numbered tokens, or a problem, and records what it was asked. */
    private static class FakeTokens implements AccessTokens {
        TokenGrant.Problem problem;
        int issued;
        final List<String> invalidated = new ArrayList<>();
        final List<String> scopesAsked = new ArrayList<>();

        @Override
        public TokenGrant accessToken(long eveCharacterId, String requiredScope) {
            scopesAsked.add(requiredScope);
            if (problem != null) {
                return TokenGrant.unavailable(problem);
            }
            return TokenGrant.of("token-" + (++issued));
        }

        @Override
        public void invalidate(long eveCharacterId) {
            invalidated.add("character " + eveCharacterId);
        }
    }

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
    private final FakeTokens tokens = new FakeTokens();
    private MockRestServiceServer esi;
    private HttpEsiClient client;

    @BeforeEach
    void setUp() {
        var builder = RestClient.builder();
        esi = MockRestServiceServer.bindTo(builder).build();
        var properties = new EsiProperties("https://esi.test", "dev@example.com", "2026-08-18", 8);
        client = new HttpEsiClient(builder, properties, cache, new EsiLimiter(clock, millis -> { }), clock, tokens);
    }

    private static String transaction(long id) {
        return """
                {"transaction_id":%d,"date":"2026-11-07T10:00:00Z","type_id":34,"location_id":60003760,"quantity":5,
                 "unit_price":3.81,"client_id":90000002,"is_buy":true,"is_personal":true,"journal_ref_id":7}""".formatted(id);
    }

    private static org.springframework.test.web.client.ResponseCreator rows(String... rows) {
        return withSuccess("[" + String.join(",", rows) + "]", MediaType.APPLICATION_JSON)
                .header("Expires", "Sun, 08 Nov 2026 22:00:00 GMT").header("ETag", "\"w1\"");
    }

    @Test
    void readsOpenOrdersWithTheOrdersScope() {
        esi.expect(requestTo(URL + "orders")).andExpect(header("Authorization", "Bearer token-1")).andRespond(rows("""
                {"order_id":6000000001,"type_id":34,"location_id":60003760,"region_id":10000002,"is_buy_order":true,
                 "range":"5","price":3.81,"volume_remain":10,"volume_total":20,"min_volume":1,"escrow":38.1,"duration":90,
                 "issued":"2026-11-01T10:00:00Z","is_corporation":false}""", """
                {"order_id":6000000002,"type_id":35,"location_id":60003760,"region_id":10000002,"range":"region",
                 "price":12.5,"volume_remain":1,"volume_total":1,"duration":30,"issued":"2026-11-01T10:00:00Z",
                 "is_corporation":true}"""));

        var orders = client.characterOrders(90000001L).data();

        assertThat(orders.getFirst().buy()).isTrue();
        assertThat(orders.getFirst().range()).isEqualTo("5");
        assertThat(orders.get(1).buy()).as("ESI leaves is_buy_order out of a sell order").isFalse();
        assertThat(orders.get(1).corporation()).isTrue();
        assertThat(tokens.scopesAsked).containsExactly("esi-markets.read_character_orders.v1");
        esi.verify();
    }

    @Test
    void walksBackThroughTransactionsUntilItReachesWhatIsStored() {
        esi.expect(requestTo(URL + "wallet/transactions")).andRespond(rows(transaction(30), transaction(29)));
        esi.expect(requestTo(URL + "wallet/transactions?from_id=29")).andRespond(rows(transaction(28), transaction(27)));

        var result = client.characterTransactions(90000001L, 27);

        assertThat(result.data()).extracting(t -> t.transactionId()).containsExactly(30L, 29L, 28L, 27L);
        esi.verify();
    }

    @Test
    void stopsWalkingWhenEsiHasNoOlderTransactions() {
        esi.expect(requestTo(URL + "wallet/transactions")).andRespond(rows(transaction(30)));
        esi.expect(requestTo(URL + "wallet/transactions?from_id=30")).andRespond(rows());

        assertThat(client.characterTransactions(90000001L, 0).data()).hasSize(1);
        esi.verify();
    }

    @Test
    void forgetsTheNewestPageWhenAnOlderOneFails() {
        esi.expect(requestTo(URL + "wallet/transactions")).andRespond(rows(transaction(30)));
        esi.expect(requestTo(URL + "wallet/transactions?from_id=30")).andRespond(withStatus(HttpStatus.BAD_GATEWAY));

        var result = client.characterTransactions(90000001L, 0);

        assertThat(result.outcome()).isEqualTo(EsiResult.Outcome.FAILED);
        assertThat(stored).as("a remembered first page would hide the rows never read").isEmpty();
    }

    @Test
    void readsTheJournalAndForgetsAllFourRoutes() {
        esi.expect(requestTo(URL + "wallet/journal?page=1")).andRespond(rows("""
                {"id":41,"date":"2026-11-07T10:00:00Z","ref_type":"brokers_fee","amount":-100.5,"balance":5000,
                 "description":"Broker fee"}"""));

        var entries = client.characterJournal(90000001L).data();

        assertThat(entries).singleElement().satisfies(entry -> {
            assertThat(entry.refType()).isEqualTo("brokers_fee");
            assertThat(entry.amount()).isEqualByComparingTo("-100.5");
        });
        assertThat(stored).isNotEmpty();
        client.forgetCharacterMarket(90000001L);
        assertThat(stored).isEmpty();
    }
}
