package com.eveassist.esi.internal;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.content;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.header;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.headerDoesNotExist;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.requestTo;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withServerError;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withStatus;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withSuccess;

import com.eveassist.esi.AccessTokens;
import com.eveassist.esi.CharacterBlueprint;
import com.eveassist.esi.EsiResult;
import com.eveassist.esi.StructureLookup;
import com.eveassist.esi.TokenGrant;
import com.eveassist.esi.CorporationJob;
import java.time.Duration;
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
import org.springframework.test.web.client.response.DefaultResponseCreator;
import org.springframework.web.client.RestClient;

/** The routes that need a character's token: the bearer header, the 401 retry and the calls that must not be made. */
@org.junit.jupiter.api.extension.ExtendWith(org.springframework.boot.test.system.OutputCaptureExtension.class)
class HttpEsiClientAssetsTest {

    private static final String PAGE_1 = "https://esi.test/characters/90000001/assets?page=1";
    private static final String CHARACTER_BLUEPRINTS = """
            [{"item_id":1000000000003,"type_id":1000,"location_id":60003760,"location_flag":"Hangar",
              "quantity":-2,"material_efficiency":8,"time_efficiency":16,"runs":12}]
            """;
    private static final String CORPORATION_BLUEPRINTS = """
            [{"item_id":1000000000004,"type_id":1001,"location_id":60003760,"location_flag":"Hangar",
              "quantity":-1,"material_efficiency":10,"time_efficiency":20,"runs":-1}]
            """;
    private static final String ASSETS = """
            [{"is_singleton":false,"item_id":1000000000001,"location_flag":"Hangar","location_id":60003760,
              "location_type":"station","quantity":1500,"type_id":34},
             {"is_singleton":true,"item_id":1000000000002,"location_flag":"Hangar","location_id":1034323745897,
              "location_type":"other","quantity":1,"type_id":587},
             {"is_blueprint_copy":true,"is_singleton":true,"item_id":1000000000003,"location_flag":"Unlocked",
              "location_id":1000000000002,"location_type":"item","quantity":1,"type_id":1000}]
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
            throw new UnsupportedOperationException();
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

    private static DefaultResponseCreator page(String body, String etag, String expires) {
        return withSuccess(body, MediaType.APPLICATION_JSON).header("ETag", etag).header("Expires", expires)
                .header("Last-Modified", "Sun, 08 Nov 2026 21:00:00 GMT");
    }

    @Test
    void readsAssetsWithTheCharactersTokenAndMapsEveryField() {
        esi.expect(requestTo(PAGE_1)).andExpect(header("Authorization", "Bearer token-1"))
                .andRespond(page(ASSETS, "\"a1\"", "Sun, 08 Nov 2026 21:05:00 GMT"));

        var result = client.characterAssets(90000001L);

        assertThat(result.outcome()).isEqualTo(EsiResult.Outcome.UPDATED);
        assertThat(result.data()).hasSize(3);
        var stack = result.data().getFirst();
        assertThat(stack.itemId()).isEqualTo(1000000000001L);
        assertThat(stack.typeId()).isEqualTo(34);
        assertThat(stack.quantity()).isEqualTo(1500);
        assertThat(stack.locationId()).isEqualTo(60003760L);
        assertThat(stack.locationType()).isEqualTo("station");
        assertThat(stack.locationFlag()).isEqualTo("Hangar");
        assertThat(stack.singleton()).isFalse();
        assertThat(stack.blueprintCopy()).isNull();
        assertThat(result.data().get(1).locationType()).isEqualTo("other");
        assertThat(result.data().get(2).blueprintCopy()).isTrue();
        assertThat(result.data().get(2).locationId()).isEqualTo(1000000000002L);
        assertThat(tokens.scopesAsked).containsExactly("esi-assets.read_assets.v1");
        esi.verify();
    }

    @Test
    void readsCharacterBlueprintsWithTheirScopeAndMapsEveryField() {
        esi.expect(requestTo("https://esi.test/characters/90000001/blueprints?page=1"))
                .andExpect(header("Authorization", "Bearer token-1"))
                .andRespond(page(CHARACTER_BLUEPRINTS, "\"bp1\"", "Sun, 08 Nov 2026 21:05:00 GMT"));

        var result = client.characterBlueprints(90000001L);

        assertThat(result.outcome()).isEqualTo(EsiResult.Outcome.UPDATED);
        assertThat(result.data()).containsExactly(new CharacterBlueprint(1000000000003L, 1000, 60003760L,
                "Hangar", -2, 8, 16, 12));
        assertThat(tokens.scopesAsked).containsExactly("esi-characters.read_blueprints.v1");
        esi.verify();
    }

    @Test
    void aBlueprintLineWithoutRunsIsAnOriginalNotAZeroRunCopy() {
        esi.expect(requestTo("https://esi.test/characters/90000001/blueprints?page=1"))
                .andRespond(page("""
                        [{"item_id":1000000000005,"type_id":1002,"location_id":60003760,"location_flag":"Hangar",
                          "quantity":-1,"material_efficiency":10,"time_efficiency":20}]
                        """, "\"bp2\"", "Sun, 08 Nov 2026 21:05:00 GMT"));

        var result = client.characterBlueprints(90000001L);

        assertThat(result.data()).containsExactly(new CharacterBlueprint(1000000000005L, 1002, 60003760L,
                "Hangar", -1, 10, 20, -1));
        esi.verify();
    }

    /** A delivered invention, with the fields of ESI's OpenAPI spec (2026-12-31). */
    private static final String CORPORATION_JOBS = """
            [{"activity_id": 8, "blueprint_id": 1000000000004, "blueprint_location_id": 1035607567788,
              "blueprint_type_id": 2001, "completed_character_id": 90000009, "completed_date": "2026-11-08T20:00:00Z",
              "cost": 12.5, "duration": 3600, "end_date": "2026-11-08T19:00:00Z", "facility_id": 60003760,
              "installer_id": 90000001, "job_id": 500000001, "licensed_runs": 1, "location_id": 60003760,
              "output_location_id": 1035607567788, "probability": 0.34, "product_type_id": 2020, "runs": 3,
              "start_date": "2026-11-08T18:00:00Z", "status": "delivered", "successful_runs": 1}]
            """;

    private static final String JOBS_PAGE = "https://esi.test/corporations/98000001/industry/jobs?include_completed=true&page=1";

    @Test
    void readsCorporationJobsDeliveredOnesIncluded() {
        esi.expect(requestTo(JOBS_PAGE))
                .andExpect(header("Authorization", "Bearer token-1"))
                .andRespond(page(CORPORATION_JOBS, "\"j1\"", "Sun, 08 Nov 2026 21:05:00 GMT"));

        var result = client.corporationJobs(98000001L, 90000002L);

        assertThat(result.data()).containsExactly(new CorporationJob(500000001L, 90000001L, 60003760L, 60003760L, 8,
                1000000000004L, 2001, 1035607567788L, 1035607567788L, 2020, 3, 1, "delivered",
                Instant.parse("2026-11-08T18:00:00Z"), Instant.parse("2026-11-08T19:00:00Z"),
                Instant.parse("2026-11-08T20:00:00Z")));
        assertThat(tokens.scopesAsked).containsExactly("esi-industry.read_corporation_jobs.v1");
        esi.verify();
    }

    @Test
    void forgettingTheJobsMakesTheNextReadTakeTheWholeListAgain() {
        esi.expect(requestTo(JOBS_PAGE)).andRespond(page(CORPORATION_JOBS, "\"j1\"", "Sun, 08 Nov 2026 21:05:00 GMT"));
        client.corporationJobs(98000001L, 90000002L);
        esi.verify();
        esi.reset();
        esi.expect(requestTo(JOBS_PAGE)).andExpect(headerDoesNotExist("If-None-Match"))
                .andRespond(page(CORPORATION_JOBS, "\"j1\"", "Sun, 08 Nov 2026 21:05:00 GMT"));

        client.forgetCorporationJobs(98000001L);

        assertThat(client.corporationJobs(98000001L, 90000002L).outcome()).isEqualTo(EsiResult.Outcome.UPDATED);
        esi.verify();
    }

    @Test
    void readsCorporationBlueprintsWithTheDirectorsScope() {
        esi.expect(requestTo("https://esi.test/corporations/98000001/blueprints?page=1"))
                .andExpect(header("Authorization", "Bearer token-1"))
                .andRespond(page(CORPORATION_BLUEPRINTS, "\"cbp1\"", "Sun, 08 Nov 2026 21:05:00 GMT"));

        var result = client.corporationBlueprints(98000001L, 90000002L);

        assertThat(result.outcome()).isEqualTo(EsiResult.Outcome.UPDATED);
        assertThat(result.data()).containsExactly(new CharacterBlueprint(1000000000004L, 1001, 60003760L,
                "Hangar", -1, 10, 20, -1));
        assertThat(tokens.scopesAsked).containsExactly("esi-corporations.read_blueprints.v1");
        esi.verify();
    }

    @Test
    void doesNotCallAgainBeforeTheCopyExpiresAndTakesA304AsUnchanged() {
        esi.expect(requestTo(PAGE_1)).andRespond(page(ASSETS, "\"a1\"", "Sun, 08 Nov 2026 21:05:00 GMT"));
        client.characterAssets(90000001L);

        clock.advance(Duration.ofMinutes(4));
        assertThat(client.characterAssets(90000001L).outcome()).isEqualTo(EsiResult.Outcome.UNCHANGED);

        clock.advance(Duration.ofMinutes(2));
        esi.verify();
        esi.reset();
        esi.expect(requestTo(PAGE_1)).andExpect(header("If-None-Match", "\"a1\""))
                .andRespond(withStatus(HttpStatus.NOT_MODIFIED).header("Expires", "Sun, 08 Nov 2026 21:11:00 GMT"));

        assertThat(client.characterAssets(90000001L).outcome()).isEqualTo(EsiResult.Outcome.UNCHANGED);
        esi.verify();
    }

    @Test
    void saysWhenTheStoredCopyExpiresWithoutAskingEsi() {
        assertThat(client.characterAssetsExpire(90000001L)).isEmpty();
        esi.expect(requestTo(PAGE_1)).andRespond(page(ASSETS, "\"a1\"", "Sun, 08 Nov 2026 21:05:00 GMT"));
        client.characterAssets(90000001L);
        esi.verify();
        esi.reset();

        assertThat(client.characterAssetsExpire(90000001L)).contains(java.time.Instant.parse("2026-11-08T21:05:00Z"));
        client.forgetCharacter(90000001L);
        assertThat(client.characterAssetsExpire(90000001L)).isEmpty();
    }

    @Test
    void aForgottenCharacterIsAskedForInFullAndNotWithTheOldETag() {
        esi.expect(requestTo(PAGE_1)).andRespond(page(ASSETS, "\"a1\"", "Sun, 08 Nov 2026 21:05:00 GMT"));
        client.characterAssets(90000001L);
        clock.advance(Duration.ofMinutes(6));
        esi.verify();
        esi.reset();

        client.forgetCharacter(90000001L);

        // without the ETag, ESI cannot answer 304: the whole list comes back, which is what a re-linked character needs
        esi.expect(requestTo(PAGE_1)).andExpect(headerDoesNotExist("If-None-Match"))
                .andRespond(page(ASSETS, "\"a2\"", "Sun, 08 Nov 2026 21:15:00 GMT"));
        var result = client.characterAssets(90000001L);

        assertThat(result.outcome()).isEqualTo(EsiResult.Outcome.UPDATED);
        assertThat(result.data()).hasSize(3);
        esi.verify();
    }

    @Test
    void forgettingOneCharacterLeavesAnotherWithASimilarIdAlone() {
        var shorter = "https://esi.test/characters/123/assets?page=1";
        var longer = "https://esi.test/characters/1234/assets?page=1";
        esi.expect(requestTo(shorter)).andRespond(page(ASSETS, "\"s1\"", "Sun, 08 Nov 2026 21:05:00 GMT"));
        esi.expect(requestTo(longer)).andRespond(page(ASSETS, "\"l1\"", "Sun, 08 Nov 2026 21:05:00 GMT"));
        client.characterAssets(123L);
        client.characterAssets(1234L);
        clock.advance(Duration.ofMinutes(6));
        esi.verify();
        esi.reset();

        client.forgetCharacter(123L);

        esi.expect(requestTo(shorter)).andExpect(headerDoesNotExist("If-None-Match"))
                .andRespond(page(ASSETS, "\"s2\"", "Sun, 08 Nov 2026 21:15:00 GMT"));
        esi.expect(requestTo(longer)).andExpect(header("If-None-Match", "\"l1\""))
                .andRespond(withStatus(HttpStatus.NOT_MODIFIED).header("Expires", "Sun, 08 Nov 2026 21:15:00 GMT"));
        assertThat(client.characterAssets(123L).outcome()).isEqualTo(EsiResult.Outcome.UPDATED);
        assertThat(client.characterAssets(1234L).outcome()).isEqualTo(EsiResult.Outcome.UNCHANGED);
        esi.verify();
    }

    @Test
    void aForgottenCorporationIsAskedForInFullAndNotWithTheOldETag() {
        var route = "https://esi.test/corporations/98000001/assets?page=1";
        esi.expect(requestTo(route)).andRespond(page(ASSETS, "\"c1\"", "Sun, 08 Nov 2026 21:05:00 GMT"));
        client.corporationAssets(98000001L, 90000001L);
        clock.advance(Duration.ofMinutes(6));
        esi.verify();
        esi.reset();

        client.forgetCorporation(98000001L);

        esi.expect(requestTo(route)).andExpect(headerDoesNotExist("If-None-Match"))
                .andRespond(page(ASSETS, "\"c2\"", "Sun, 08 Nov 2026 21:15:00 GMT"));
        assertThat(client.corporationAssets(98000001L, 90000001L).outcome()).isEqualTo(EsiResult.Outcome.UPDATED);
        esi.verify();
    }

    @Test
    void keepsEachCharactersCopyApart() {
        esi.expect(requestTo(PAGE_1)).andRespond(page(ASSETS, "\"a1\"", "Sun, 08 Nov 2026 21:05:00 GMT"));
        esi.expect(requestTo("https://esi.test/characters/90000002/assets?page=1"))
                .andRespond(page("[]", "\"b1\"", "Sun, 08 Nov 2026 21:05:00 GMT"));
        client.characterAssets(90000001L);

        var other = client.characterAssets(90000002L);

        assertThat(other.outcome()).isEqualTo(EsiResult.Outcome.UPDATED);
        assertThat(other.data()).isEmpty();
        esi.verify();
    }

    @Test
    void forgetsARefusedTokenAndAsksOnceMoreWithANewOne() {
        esi.expect(requestTo(PAGE_1)).andExpect(header("Authorization", "Bearer token-1"))
                .andRespond(withStatus(HttpStatus.UNAUTHORIZED));
        esi.expect(requestTo(PAGE_1)).andExpect(header("Authorization", "Bearer token-2"))
                .andRespond(page(ASSETS, "\"a1\"", "Sun, 08 Nov 2026 21:05:00 GMT"));

        var result = client.characterAssets(90000001L);

        assertThat(result.outcome()).isEqualTo(EsiResult.Outcome.UPDATED);
        assertThat(tokens.invalidated).containsExactly("character 90000001");
        esi.verify();
    }

    @Test
    void stopsAfterOneRetryWhenTheNewTokenIsRefusedToo() {
        esi.expect(requestTo(PAGE_1)).andRespond(withStatus(HttpStatus.UNAUTHORIZED));
        esi.expect(requestTo(PAGE_1)).andRespond(withStatus(HttpStatus.UNAUTHORIZED));

        var result = client.characterAssets(90000001L);

        assertThat(result.outcome()).isEqualTo(EsiResult.Outcome.FAILED);
        assertThat(result.problem()).contains("401").doesNotContain("token-");
        esi.verify();
    }

    @Test
    void doesNotCallEsiForACharacterWithoutTheScopeOrNeedingAuthorization() {
        for (var problem : TokenGrant.Problem.values()) {
            tokens.problem = problem;

            var result = client.characterAssets(90000001L);

            assertThat(result.outcome()).isEqualTo(EsiResult.Outcome.FAILED);
            assertThat(result.problem()).isNotBlank();
        }
        // the mock server was given no expectation, so any request would have failed the test
        esi.verify();
    }

    @Test
    void readsAStructureNameWithTheCharactersTokenAndTheStructuresScope() {
        esi.expect(requestTo("https://esi.test/universe/structures/1023603822720"))
                .andExpect(header("Authorization", "Bearer token-1"))
                .andRespond(withSuccess("""
                        {"name":"Jita - Trade Hub","owner_id":98000001,"position":{"x":1,"y":2,"z":3},
                         "solar_system_id":30000142,"type_id":35834}""", MediaType.APPLICATION_JSON));

        var answer = client.structure(90000001L, 1023603822720L);

        assertThat(answer.status()).isEqualTo(StructureLookup.Status.FOUND);
        assertThat(answer.name()).isEqualTo("Jita - Trade Hub");
        assertThat(answer.solarSystemId()).isEqualTo(30000142);
        assertThat(tokens.scopesAsked).containsExactly("esi-universe.read_structures.v1");
        esi.verify();
    }

    @Test
    void aStructureTheCharacterMayNotDockAtIsAnAnswerNotAFailure() {
        esi.expect(requestTo("https://esi.test/universe/structures/1")).andRespond(withStatus(HttpStatus.FORBIDDEN));
        esi.expect(requestTo("https://esi.test/universe/structures/2")).andRespond(withStatus(HttpStatus.NOT_FOUND));

        assertThat(client.structure(90000001L, 1L).status()).isEqualTo(StructureLookup.Status.NO_ACCESS);
        assertThat(client.structure(90000001L, 2L).status()).isEqualTo(StructureLookup.Status.NOT_FOUND);
        esi.verify();
    }

    @Test
    void aStructureAskedAfterA401UsesANewTokenOnceAndNeverLoops() {
        esi.expect(requestTo("https://esi.test/universe/structures/1")).andExpect(header("Authorization", "Bearer token-1"))
                .andRespond(withStatus(HttpStatus.UNAUTHORIZED));
        esi.expect(requestTo("https://esi.test/universe/structures/1")).andExpect(header("Authorization", "Bearer token-2"))
                .andRespond(withStatus(HttpStatus.UNAUTHORIZED));

        var answer = client.structure(90000001L, 1L);

        assertThat(answer.status()).isEqualTo(StructureLookup.Status.FAILED);
        assertThat(tokens.invalidated).hasSize(1);
        esi.verify();
    }

    @Test
    void aRefusalCarriesEsisOwnWordsSoItsCauseCanBeSeen() {
        esi.expect(requestTo("https://esi.test/universe/structures/1"))
                .andRespond(withStatus(HttpStatus.FORBIDDEN).contentType(MediaType.APPLICATION_JSON)
                        .body("{\"error\":\"Forbidden\"}"));

        var answer = client.structure(90000001L, 1L);

        assertThat(answer.status()).isEqualTo(StructureLookup.Status.NO_ACCESS);
        assertThat(answer.problem()).contains("Forbidden").doesNotContain("token-");
    }

    @Test
    void aStructureServerErrorOrAMissingTokenIsAFailureWithAReason() {
        esi.expect(requestTo("https://esi.test/universe/structures/1")).andRespond(withServerError());
        var serverError = client.structure(90000001L, 1L);
        assertThat(serverError.status()).isEqualTo(StructureLookup.Status.FAILED);
        assertThat(serverError.problem()).isNotBlank();

        tokens.problem = TokenGrant.Problem.MISSING_SCOPE;
        var noScope = client.structure(90000001L, 3L);

        assertThat(noScope.status()).isEqualTo(StructureLookup.Status.FAILED);
        assertThat(noScope.problem()).contains("esi-universe.read_structures.v1");
    }

    @Test
    void publicRoutesCarryNoAuthorizationHeader() {
        esi.expect(requestTo("https://esi.test/markets/10000002/orders?type_id=34&page=1"))
                .andExpect(headerDoesNotExist("Authorization"))
                .andRespond(page("[]", "\"o\"", "Sun, 08 Nov 2026 21:05:00 GMT"));

        client.marketOrders(10000002, 34);

        assertThat(tokens.scopesAsked).isEmpty();
        esi.verify();
    }

    // ---- corporations

    @Test
    void readsACorporationsAssetsWithTheDirectorsTokenAndTheCorporationScope() {
        esi.expect(requestTo("https://esi.test/corporations/98000001/assets?page=1"))
                .andExpect(header("Authorization", "Bearer token-1"))
                .andRespond(page("""
                        [{"is_singleton":false,"item_id":1040000000001,"location_flag":"OfficeFolder",
                          "location_id":60003760,"location_type":"station","quantity":1,"type_id":27},
                         {"is_singleton":false,"item_id":1040000000002,"location_flag":"CorpSAG2",
                          "location_id":1040000000001,"location_type":"item","quantity":900,"type_id":34}]
                        """, "\"c1\"", "Sun, 08 Nov 2026 21:05:00 GMT"));

        var result = client.corporationAssets(98000001L, 90000001L);

        assertThat(result.outcome()).isEqualTo(EsiResult.Outcome.UPDATED);
        assertThat(result.data()).hasSize(2);
        assertThat(result.data().get(1).locationFlag()).isEqualTo("CorpSAG2");
        assertThat(result.data().get(1).quantity()).isEqualTo(900);
        assertThat(tokens.scopesAsked).containsExactly("esi-assets.read_corporation_assets.v1");
        esi.verify();
    }

    @Test
    void aCorporationsAssetsAreCachedLikeACharactersAndAForbiddenDirectorIsAFailure() {
        esi.expect(requestTo("https://esi.test/corporations/98000001/assets?page=1"))
                .andRespond(page("[]", "\"c1\"", "Sun, 08 Nov 2026 21:05:00 GMT"));
        client.corporationAssets(98000001L, 90000001L);
        clock.advance(Duration.ofMinutes(1));

        assertThat(client.corporationAssets(98000001L, 90000001L).outcome()).isEqualTo(EsiResult.Outcome.UNCHANGED);

        clock.advance(Duration.ofMinutes(10));
        esi.reset();
        esi.expect(requestTo("https://esi.test/corporations/98000001/assets?page=1"))
                .andRespond(withStatus(HttpStatus.FORBIDDEN));
        var refused = client.corporationAssets(98000001L, 90000001L);

        assertThat(refused.outcome()).isEqualTo(EsiResult.Outcome.FAILED);
        assertThat(refused.problem()).contains("403");
        esi.verify();
    }

    @Test
    void readsTheHangarNamesWithTheDirectorsTokenAndTheDivisionsScope() {
        esi.expect(requestTo("https://esi.test/corporations/98000001/divisions"))
                .andExpect(header("Authorization", "Bearer token-1"))
                .andRespond(withSuccess("""
                        {"hangar":[{"division":1,"name":"Master Wallet"},{"division":2,"name":"Production"},
                                   {"division":3}],
                         "wallet":[{"division":1,"name":"Wallet"}]}""", MediaType.APPLICATION_JSON));

        var result = client.corporationHangars(98000001L, 90000001L);

        assertThat(result.outcome()).isEqualTo(EsiResult.Outcome.UPDATED);
        assertThat(result.data()).containsOnly(Map.entry(1, "Master Wallet"), Map.entry(2, "Production"));
        assertThat(tokens.scopesAsked).containsExactly("esi-corporations.read_divisions.v1");
        esi.verify();
    }

    @Test
    void readsACharactersRolesWithItsTokenAndTheRolesScope() {
        esi.expect(requestTo("https://esi.test/characters/90000001/roles"))
                .andExpect(header("Authorization", "Bearer token-1"))
                .andRespond(withSuccess("""
                        {"roles":["Director","Factory_Manager"],"roles_at_base":["Director"]}""",
                        MediaType.APPLICATION_JSON));

        var result = client.characterRoles(90000001L);

        assertThat(result.data()).containsExactlyInAnyOrder("Director", "Factory_Manager");
        assertThat(tokens.scopesAsked).containsExactly("esi-characters.read_corporation_roles.v1");
        esi.verify();
    }

    @Test
    void aCharacterWithNoRolesGetsAnEmptySet() {
        esi.expect(requestTo("https://esi.test/characters/90000001/roles"))
                .andRespond(withSuccess("{}", MediaType.APPLICATION_JSON));

        assertThat(client.characterRoles(90000001L).data()).isEmpty();
    }

    @Test
    void theCorporationOfACharacterAndTheNameOfACorporationArePublicAndCarryNoToken() {
        esi.expect(requestTo("https://esi.test/characters/90000001"))
                .andExpect(headerDoesNotExist("Authorization"))
                .andRespond(withSuccess("""
                        {"name":"Alt One","corporation_id":98000001,"birthday":"2010-01-01T00:00:00Z"}""",
                        MediaType.APPLICATION_JSON));
        esi.expect(requestTo("https://esi.test/corporations/98000001"))
                .andExpect(headerDoesNotExist("Authorization"))
                .andRespond(withSuccess("""
                        {"name":"Test Industries","ticker":"TEST","member_count":9}""", MediaType.APPLICATION_JSON));

        assertThat(client.characterCorporationId(90000001L).data()).isEqualTo(98000001L);
        assertThat(client.corporationName(98000001L).data()).isEqualTo("Test Industries");
        assertThat(tokens.scopesAsked).isEmpty();
        esi.verify();
    }

    @Test
    void aRolesCallForACharacterWithoutTheScopeIsNotMade() {
        tokens.problem = TokenGrant.Problem.MISSING_SCOPE;

        var result = client.characterRoles(90000001L);

        assertThat(result.outcome()).isEqualTo(EsiResult.Outcome.FAILED);
        assertThat(result.problem()).contains("esi-characters.read_corporation_roles.v1");
        esi.verify();
    }

    @Test
    void aServerErrorOnAnObjectRouteIsAFailureWithAReason() {
        esi.expect(requestTo("https://esi.test/corporations/98000001")).andRespond(withServerError());

        var result = client.corporationName(98000001L);

        assertThat(result.outcome()).isEqualTo(EsiResult.Outcome.FAILED);
        assertThat(result.problem()).isNotBlank();
    }

    // ---- the names players gave to containers and ships

    @Test
    void asksForTheNamesOfItemsWithACharactersTokenAndLeavesOutItemsWithoutOne() {
        esi.expect(requestTo("https://esi.test/characters/90000001/assets/names"))
                .andExpect(org.springframework.test.web.client.match.MockRestRequestMatchers
                        .method(org.springframework.http.HttpMethod.POST))
                .andExpect(header("Authorization", "Bearer token-1"))
                .andExpect(org.springframework.test.web.client.match.MockRestRequestMatchers.content()
                        .string("[1000000000002,1000000000003,1000000000004]"))
                // sent with its length, not as a chunked stream
                .andExpect(header("Content-Length", "43"))
                .andExpect(headerDoesNotExist("Transfer-Encoding"))
                .andRespond(withSuccess("""
                        [{"item_id":1000000000002,"name":"Mining gear"},
                         {"item_id":1000000000003,"name":"None"},
                         {"item_id":1000000000004,"name":"  "}]""", MediaType.APPLICATION_JSON));

        var result = client.characterAssetNames(90000001L, List.of(1000000000002L, 1000000000003L, 1000000000004L));

        assertThat(result.outcome()).isEqualTo(EsiResult.Outcome.UPDATED);
        // "None" is ESI's word for no name, and a name of only spaces is a name
        assertThat(result.data()).containsOnly(Map.entry(1000000000002L, "Mining gear"),
                Map.entry(1000000000004L, "  "));
        assertThat(tokens.scopesAsked).containsExactly("esi-assets.read_assets.v1");
        esi.verify();
    }

    @Test
    void asksForACorporationsNamesWithTheDirectorsTokenAndTheCorporationScope() {
        esi.expect(requestTo("https://esi.test/corporations/98000001/assets/names"))
                .andExpect(header("Authorization", "Bearer token-1"))
                .andRespond(withSuccess("""
                        [{"item_id":7,"name":"Ammo"}]""", MediaType.APPLICATION_JSON));

        var result = client.corporationAssetNames(98000001L, 90000001L, List.of(7L));

        assertThat(result.data()).containsOnly(Map.entry(7L, "Ammo"));
        assertThat(tokens.scopesAsked).containsExactly("esi-assets.read_corporation_assets.v1");
        esi.verify();
    }

    @Test
    void asksInChunksOfAThousandAndOneFailedChunkFailsTheWholeResult() {
        var ids = new ArrayList<Long>();
        for (long id = 1; id <= 1500; id++) {
            ids.add(id);
        }
        esi.expect(requestTo("https://esi.test/characters/90000001/assets/names"))
                .andRespond(withSuccess("[{\"item_id\":1,\"name\":\"First\"}]", MediaType.APPLICATION_JSON));
        esi.expect(requestTo("https://esi.test/characters/90000001/assets/names"))
                .andRespond(withServerError());

        var result = client.characterAssetNames(90000001L, ids);

        // two calls were made (1000, then 500), and a half answer is not given as if it were whole
        assertThat(result.outcome()).isEqualTo(EsiResult.Outcome.FAILED);
        assertThat(result.data()).isNull();
        esi.verify();
    }

    @Test
    void aRefusedNamesCallIsHalvedUntilTheRefusedItemIsFoundAndLogged(
            org.springframework.boot.test.system.CapturedOutput output) {
        var uri = "https://esi.test/corporations/98000001/assets/names";
        var refused = withStatus(HttpStatus.NOT_FOUND).contentType(MediaType.APPLICATION_JSON)
                .body("{\"error\":\"Invalid IDs in the request\"}");
        esi.expect(requestTo(uri)).andExpect(content().string("[11,12,13,14]")).andRespond(refused);
        esi.expect(requestTo(uri)).andExpect(content().string("[11,12]")).andRespond(refused);
        esi.expect(requestTo(uri)).andExpect(content().string("[11]")).andRespond(withSuccess("[]", MediaType.APPLICATION_JSON));
        esi.expect(requestTo(uri)).andExpect(content().string("[12]")).andRespond(refused);
        esi.expect(requestTo(uri)).andExpect(content().string("[13,14]")).andRespond(withSuccess("[]", MediaType.APPLICATION_JSON));

        var result = client.corporationAssetNames(98000001L, 90000001L, List.of(11L, 12L, 13L, 14L));

        // the probing changes nothing: the call still failed as a whole
        assertThat(result.outcome()).isEqualTo(EsiResult.Outcome.FAILED);
        assertThat(result.problem()).contains("404").contains("Invalid IDs in the request");
        assertThat(output.getOut() + output.getErr()).contains("ESI refused item 12 in corporations/{id}/assets/names")
                .doesNotContain("refused item 11").doesNotContain("refused item 13");
        esi.verify();
    }

    @Test
    void aNamesCallAfterA401UsesANewTokenOnceAndNeverLoops() {
        esi.expect(requestTo("https://esi.test/characters/90000001/assets/names"))
                .andExpect(header("Authorization", "Bearer token-1")).andRespond(withStatus(HttpStatus.UNAUTHORIZED));
        esi.expect(requestTo("https://esi.test/characters/90000001/assets/names"))
                .andExpect(header("Authorization", "Bearer token-2")).andRespond(withStatus(HttpStatus.UNAUTHORIZED));

        var result = client.characterAssetNames(90000001L, List.of(1L));

        assertThat(result.outcome()).isEqualTo(EsiResult.Outcome.FAILED);
        assertThat(tokens.invalidated).hasSize(1);
        esi.verify();
    }

    @Test
    void aNamesCallForACharacterWithoutTheScopeIsNotMade() {
        tokens.problem = TokenGrant.Problem.MISSING_SCOPE;

        var result = client.characterAssetNames(90000001L, List.of(1L));

        assertThat(result.outcome()).isEqualTo(EsiResult.Outcome.FAILED);
        esi.verify();
    }

    @Test
    void namesKeepEverySpaceTheyWereTypedWithBecausePlayersUseThemToOrderTheirLists() {
        esi.expect(requestTo("https://esi.test/characters/90000001/assets/names"))
                .andRespond(withSuccess("""
                        [{"item_id":1,"name":"   PI - T1 "},{"item_id":2,"name":" "},{"item_id":3,"name":""},
                         {"item_id":4,"name":"None"},{"item_id":5,"name":"Raven  Prime"}]""",
                        MediaType.APPLICATION_JSON));

        var result = client.characterAssetNames(90000001L, List.of(1L, 2L, 3L, 4L, 5L));

        // an empty name and ESI's "None" mean no name, nothing else does, and nothing is trimmed or squeezed
        assertThat(result.data()).containsOnly(Map.entry(1L, "   PI - T1 "), Map.entry(2L, " "),
                Map.entry(5L, "Raven  Prime"));
    }

    @Test
    void aRefusedNamesCallCarriesEsisOwnWordsSoTheCauseCanBeSeen() {
        esi.expect(requestTo("https://esi.test/characters/90000001/assets/names"))
                .andRespond(withStatus(HttpStatus.BAD_REQUEST).contentType(MediaType.APPLICATION_JSON)
                        .body("{\"error\":\"Invalid IDs: [1000000000002]\"}"));

        var result = client.characterAssetNames(90000001L, List.of(1000000000002L));

        assertThat(result.outcome()).isEqualTo(EsiResult.Outcome.FAILED);
        assertThat(result.problem()).contains("400").contains("Invalid IDs: [1000000000002]");
    }
}
