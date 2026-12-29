package com.eveassist.esi.internal;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.content;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.header;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.headerDoesNotExist;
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

/** A character's notifications and the public names. The answers have the shape of real ones, with made-up ids. */
class HttpEsiClientPlanetsTest {

    private static final String LIST = "https://esi.test/characters/90000001/planets";
    private static final String COLONY = LIST + "/40000001";
    private static final String EXPIRES = "Sun, 08 Nov 2026 21:10:00 GMT";
    private static final String COLONIES = """
            [{"last_update":"2026-12-27T22:13:05Z","num_pins":12,"owner_id":90000001,"planet_id":40000001,
              "planet_type":"barren","solar_system_id":30000142,"upgrade_level":5}]
            """;
    /** A factory, a storage pin and a running extractor, as ESI sent them, with fewer heads and made-up ids. */
    private static final String LAYOUT = """
            {"links":[{"destination_pin_id":2,"link_level":0,"source_pin_id":1}],
             "pins":[
              {"contents":[{"amount":794,"type_id":2306}],"last_cycle_start":"2026-12-11T00:18:41Z","latitude":2.08,
               "longitude":0.64,"pin_id":1000000000001,"schematic_id":129,"type_id":2471},
              {"contents":[],"latitude":2.1,"longitude":0.62,"pin_id":1000000000002,"type_id":2551},
              {"contents":[{"amount":4200,"type_id":2308}],"expiry_time":"2026-12-31T23:48:38Z","extractor_details":{"cycle_time":3600,
                 "head_radius":0.021441621705889702,"heads":[{"head_id":0,"latitude":1.65,"longitude":0.95},
                 {"head_id":1,"latitude":1.74,"longitude":1.01}],"product_type_id":2308,"qty_per_cycle":9897},
               "install_time":"2026-12-27T23:48:38Z","last_cycle_start":"2026-12-27T23:48:38Z","latitude":2.09,
               "longitude":0.67,"pin_id":1000000000003,"type_id":2848}],
             "routes":[]}
            """;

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

    @Test
    void readsTheColoniesAndOneLayoutWithTheCharactersToken() {
        esi.expect(requestTo(LIST)).andExpect(header("Authorization", "Bearer token-1"))
                .andRespond(withSuccess(COLONIES, MediaType.APPLICATION_JSON).header("Expires", EXPIRES));
        esi.expect(requestTo(COLONY)).andExpect(header("Authorization", "Bearer token-2"))
                .andRespond(withSuccess(LAYOUT, MediaType.APPLICATION_JSON).header("Expires", EXPIRES));

        var colony = client.characterColonies(90000001L).data().getFirst();
        var pins = client.characterColony(90000001L, 40000001L).data();

        assertThat(colony.solarSystemId()).isEqualTo(30000142);
        assertThat(colony.planetType()).isEqualTo("barren");
        assertThat(colony.lastUpdate()).isEqualTo(Instant.parse("2026-12-27T22:13:05Z"));
        assertThat(pins).hasSize(3);
        assertThat(pins.getFirst().schematicId()).isEqualTo(129);
        assertThat(pins.getFirst().extractor()).isNull();
        assertThat(pins.get(1).schematicId()).isNull();
        var extractor = pins.getLast();
        assertThat(extractor.installTime()).isEqualTo(Instant.parse("2026-12-27T23:48:38Z"));
        assertThat(extractor.expiryTime()).isEqualTo(Instant.parse("2026-12-31T23:48:38Z"));
        assertThat(extractor.extractor().productTypeId()).isEqualTo(2308);
        assertThat(extractor.extractor().cycleTime()).isEqualTo(3600);
        assertThat(extractor.extractor().qtyPerCycle()).isEqualTo(9897);
        assertThat(extractor.extractor().heads()).containsExactly(new com.eveassist.esi.ColonyPin.Head(0, 1.65, 0.95),
                new com.eveassist.esi.ColonyPin.Head(1, 1.74, 1.01));
        assertThat(extractor.contents()).containsExactly(new com.eveassist.esi.ColonyPin.Content(2308, 4200));
        assertThat(tokens.scopesAsked).containsOnly("esi-planets.manage_planets.v1");
    }

    @Test
    void storesNothingThatNamesThePlanet() {
        esi.expect(requestTo(LIST)).andRespond(withSuccess(COLONIES, MediaType.APPLICATION_JSON)
                .header("ETag", "\"l1\"").header("Expires", EXPIRES));
        esi.expect(requestTo(COLONY)).andRespond(withSuccess(LAYOUT, MediaType.APPLICATION_JSON)
                .header("ETag", "\"c1\"").header("Expires", EXPIRES));

        client.characterColonies(90000001L);
        client.characterColony(90000001L, 40000001L);

        assertThat(stored.keySet()).containsExactly("characters/90000001/planets");
        client.forgetCharacterColonies(90000001L);
        assertThat(stored).isEmpty();
    }

    @Test
    void aFailureDoesNotNameThePlanet() {
        esi.expect(requestTo(COLONY)).andRespond(withStatus(HttpStatus.BAD_GATEWAY));
        esi.expect(requestTo(COLONY)).andRespond(request -> {
            throw new java.io.IOException("connection reset");
        });

        assertThat(client.characterColony(90000001L, 40000001L).problem()).doesNotContain("40000001");
        assertThat(client.characterColony(90000001L, 40000001L).problem()).startsWith("ESI could not be reached")
                .doesNotContain("40000001");
    }
}
