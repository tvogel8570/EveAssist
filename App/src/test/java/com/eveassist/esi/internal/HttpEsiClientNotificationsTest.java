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
class HttpEsiClientNotificationsTest {

    private static final String URL = "https://esi.test/characters/90000001/notifications";
    /** The text is as ESI sends it: YAML in a string, with an anchor in structure notifications. */
    private static final String NOTIFICATIONS = """
            [{"notification_id":2000000002,"sender_id":1000137,"sender_type":"corporation",
              "text":"solarsystemID: 30000142\\nstructureID: &id001 1000000000001\\nstructureShowInfoData:\\n- showinfo\\n- 35833\\n- *id001\\n",
              "timestamp":"2026-12-06T16:59:00Z","type":"StructureUnderAttack","is_read":true},
             {"notification_id":2000000001,"sender_id":90000002,"sender_type":"character",
              "timestamp":"2026-12-01T10:00:00Z","type":"SomeTypeCcpAddedLater"}]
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
    void readsNotificationsWithTheCharactersTokenAndKeepsAnUnknownType() {
        esi.expect(requestTo(URL)).andExpect(header("Authorization", "Bearer token-1"))
                .andRespond(withSuccess(NOTIFICATIONS, MediaType.APPLICATION_JSON).header("ETag", "\"n1\"")
                        .header("Expires", "Sun, 08 Nov 2026 21:10:00 GMT"));

        var result = client.characterNotifications(90000001L);

        assertThat(result.outcome()).isEqualTo(EsiResult.Outcome.UPDATED);
        assertThat(result.expires()).isEqualTo(Instant.parse("2026-11-08T21:10:00Z"));
        var attack = result.data().getFirst();
        assertThat(attack.notificationId()).isEqualTo(2000000002L);
        assertThat(attack.type()).isEqualTo("StructureUnderAttack");
        assertThat(attack.senderId()).isEqualTo(1000137L);
        assertThat(attack.timestamp()).isEqualTo(Instant.parse("2026-12-06T16:59:00Z"));
        assertThat(attack.text()).startsWith("solarsystemID: 30000142\n");
        assertThat(result.data().getLast().type()).isEqualTo("SomeTypeCcpAddedLater");
        assertThat(result.data().getLast().text()).isEmpty();
        assertThat(tokens.scopesAsked).containsExactly("esi-characters.read_notifications.v1");
    }

    @Test
    void doesNotAskAgainBeforeExpiresAndForgettingMakesItReadEverythingAgain() {
        esi.expect(requestTo(URL)).andRespond(withSuccess(NOTIFICATIONS, MediaType.APPLICATION_JSON)
                .header("ETag", "\"n1\"").header("Expires", "Sun, 08 Nov 2026 21:10:00 GMT"));
        esi.expect(requestTo(URL)).andExpect(headerDoesNotExist("If-None-Match"))
                .andRespond(withSuccess(NOTIFICATIONS, MediaType.APPLICATION_JSON));
        client.characterNotifications(90000001L);

        assertThat(client.characterNotifications(90000001L).outcome()).isEqualTo(EsiResult.Outcome.UNCHANGED);
        client.forgetCharacterNotifications(90000001L);
        assertThat(client.characterNotifications(90000001L).outcome()).isEqualTo(EsiResult.Outcome.UPDATED);
        esi.verify();
    }

    @Test
    void readsPublicNamesWithoutAToken() {
        esi.expect(requestTo("https://esi.test/universe/names")).andExpect(headerDoesNotExist("Authorization"))
                .andExpect(content().json("[90000002,98000001]"))
                .andRespond(withSuccess("""
                        [{"id":90000002,"name":"Some Pilot","category":"character"},
                         {"id":98000001,"name":"Some Corp","category":"corporation"}]
                        """, MediaType.APPLICATION_JSON));

        var result = client.publicNames(List.of(90000002L, 98000001L, 90000002L));

        assertThat(result.data()).containsEntry(90000002L, "Some Pilot").containsEntry(98000001L, "Some Corp");
        assertThat(tokens.scopesAsked).isEmpty();
    }

    @Test
    void readsACharactersCorporationAndAllianceWithoutAToken() {
        esi.expect(requestTo("https://esi.test/characters/affiliation"))
                .andExpect(headerDoesNotExist("Authorization")).andExpect(content().json("[90000001]"))
                .andRespond(withSuccess("""
                        [{"character_id":90000001,"corporation_id":98000001}]
                        """, MediaType.APPLICATION_JSON));

        var result = client.characterAffiliation(90000001L);

        assertThat(result.data().corporationId()).isEqualTo(98000001L);
        assertThat(result.data().allianceId()).isNull();
    }

    @Test
    void anUnknownIdIsAFailedLookupAndNotAnException() {
        esi.expect(requestTo("https://esi.test/universe/names")).andRespond(withStatus(HttpStatus.NOT_FOUND));

        assertThat(client.publicNames(List.of(1L)).outcome()).isEqualTo(EsiResult.Outcome.FAILED);
    }
}
