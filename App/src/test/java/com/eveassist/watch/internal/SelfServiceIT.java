package com.eveassist.watch.internal;

import static org.assertj.core.api.Assertions.assertThat;

import com.eveassist.IntegrationTest;
import com.eveassist.characters.CharacterScopeSource;
import com.eveassist.identity.Viewer;
import com.eveassist.secrets.SecretCipher;
import com.eveassist.watch.WatchFixture;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.jdbc.core.simple.JdbcClient;

/** A user's switch, destinations and rules, and that no other account reaches them. */
class SelfServiceIT extends IntegrationTest {

    @Autowired
    WatchConsentService consent;
    @Autowired
    DestinationService destinations;
    @Autowired
    RuleService rules;
    @Autowired
    DestinationRepository repository;
    @Autowired
    CharacterScopeSource scopes;
    @Autowired
    WatchAccountData export;
    @Autowired
    SecretCipher cipher;
    @Autowired
    JdbcClient jdbc;
    @Autowired
    com.eveassist.characters.internal.linking.CharacterLinking linking;

    private Viewer viewer;
    private Viewer other;
    private UUID character;

    @BeforeEach
    void setUp() {
        viewer = viewerFor(newSub());
        other = viewerFor(newSub());
        character = WatchFixture.character(jdbc, viewer, WatchFixture.eveId());
    }

    private UUID destination() {
        return destinations.createSlack(viewer, "Corp Slack", "  xoxb-secret ").id();
    }

    private long count(String table) {
        return jdbc.sql("SELECT count(*) FROM " + table + " WHERE character_id = ?").param(character).query(Long.class)
                .single();
    }

    @Test
    void theTokenIsStoredEncryptedForItsDestination() {
        var id = destination();

        var stored = repository.secret(viewer.accountId(), id, "token").orElseThrow();

        assertThat(new String(stored.ciphertext())).doesNotContain("xoxb");
        assertThat(cipher.decrypt(DestinationService.context(id, "token"), stored)).isEqualTo("xoxb-secret");
        assertThat(repository.secret(other.accountId(), id, "token")).isEmpty();
    }

    @Test
    void aDestinationNeedsANameOfItsOwnAndAToken() {
        destination();

        assertThat(destinations.createSlack(viewer, "Corp Slack", "xoxb-2").result())
                .isEqualTo(DestinationService.Result.NAME_TAKEN);
        assertThat(destinations.createSlack(viewer, " ", "xoxb-2").result())
                .isEqualTo(DestinationService.Result.INVALID_NAME);
        assertThat(destinations.createSlack(viewer, "Second", "two words").result())
                .isEqualTo(DestinationService.Result.INVALID_TOKEN);
        assertThat(destinations.list(viewer)).hasSize(1);
    }

    @Test
    void anotherAccountCanNeitherSeeNorChangeAnything() {
        var id = destination();
        consent.turnOn(viewer, character);
        rules.create(viewer, character, WatchFixture.rule(id));
        var rule = rules.rules(viewer, character).getFirst().id();

        assertThat(consent.turnOff(other, character)).isEqualTo(WatchConsentService.Result.NOT_FOUND);
        assertThat(rules.rules(other, character)).isEmpty();
        assertThat(rules.update(other, rule, WatchFixture.rule(id))).isEqualTo(RuleService.Result.NOT_FOUND);
        assertThat(rules.delete(other, rule)).isEqualTo(RuleService.Result.NOT_FOUND);
        assertThat(destinations.list(other)).isEmpty();
        assertThat(destinations.replaceToken(other, id, "xoxb-x")).isEqualTo(DestinationService.Result.NOT_FOUND);
        assertThat(destinations.delete(other, id)).isEqualTo(DestinationService.Result.NOT_FOUND);
    }

    @Test
    void aRuleCannotSendToAnotherAccountsDestination() {
        var theirs = destinations.createSlack(other, "Theirs", "xoxb-theirs").id();
        consent.turnOn(viewer, character);

        assertThat(rules.create(viewer, character, WatchFixture.rule(theirs)))
                .isEqualTo(RuleService.Result.NO_DESTINATION);
    }

    @Test
    void aRuleNeedsTheSwitchOnAndAChannelAndATypeAndAShortIntro() {
        var id = destination();
        assertThat(rules.create(viewer, character, WatchFixture.rule(id))).isEqualTo(RuleService.Result.NOT_TURNED_ON);
        consent.turnOn(viewer, character);

        assertThat(rules.create(viewer, character, new RuleRepository.Settings(Set.of(), Ping.NONE, id, "#a", null,
                Layout.FULL))).isEqualTo(RuleService.Result.NO_TYPES);
        assertThat(rules.create(viewer, character, new RuleRepository.Settings(Set.of(AlertType.POCO_ATTACKED),
                Ping.NONE, id, "two words", null, Layout.FULL))).isEqualTo(RuleService.Result.INVALID_CHANNEL);
        assertThat(rules.create(viewer, character, new RuleRepository.Settings(Set.of(AlertType.POCO_ATTACKED),
                Ping.NONE, id, "#a", "x".repeat(201), Layout.SHORT))).isEqualTo(RuleService.Result.INVALID_INTRO);
    }

    @Test
    void turningTheSwitchOffDeletesTheRulesAndKeepsTheDestination() {
        var id = destination();
        consent.turnOn(viewer, character);
        rules.create(viewer, character, WatchFixture.rule(id));

        consent.turnOff(viewer, character);

        assertThat(count("watch_rule")).isZero();
        assertThat(destinations.list(viewer)).extracting(DestinationRepository.Destination::id).containsExactly(id);
    }

    @Test
    void aDestinationInUseCannotBeDeleted() {
        var id = destination();
        consent.turnOn(viewer, character);
        rules.create(viewer, character, WatchFixture.rule(id));

        assertThat(destinations.delete(viewer, id)).isEqualTo(DestinationService.Result.IN_USE);
        assertThat(destinations.list(viewer).getFirst().rules()).isEqualTo(1);
    }

    @Test
    void deletingTheAccountRemovesRulesAndDestinationsTogether() {
        var id = destination();
        consent.turnOn(viewer, character);
        rules.create(viewer, character, WatchFixture.rule(id));

        jdbc.sql("DELETE FROM account WHERE public_id = ?").param(viewer.accountId().value()).update();

        assertThat(count("watch_rule")).isZero();
        assertThat(destinations.list(viewer)).isEmpty();
    }

    @Test
    void onlyACharacterWithTheSwitchOnNeedsTheNotificationScope() {
        assertThat(scopes.extraScopes(character)).isEmpty();

        consent.turnOn(viewer, character);

        assertThat(scopes.extraScopes(character)).contains("esi-characters.read_notifications.v1",
                "esi-universe.read_structures.v1");
        assertThat(linking.start(viewer, character).orElseThrow().authorizeUrl()).contains("read_notifications");
        assertThat(linking.start(other, character)).isEmpty();
    }

    @Test
    void theExportHasRulesAndDestinationNamesAndNeverAToken() {
        var id = destination();
        consent.turnOn(viewer, character);
        rules.create(viewer, character, WatchFixture.rule(id));

        var sections = export.sections(viewer.accountId());

        assertThat(sections.get("attackWatch").getFirst()).containsEntry("character", "Watched Alt");
        assertThat(sections.get("attackDestinations"))
                .containsExactly(Map.of("name", "Corp Slack", "service", "SLACK"));
        assertThat(List.copyOf(sections.values()).toString()).contains("Corp Slack").doesNotContain("xoxb");
    }
}
