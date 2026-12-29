package com.eveassist.planetary.internal.background;

import static org.assertj.core.api.Assertions.assertThat;

import com.eveassist.IntegrationTest;
import com.eveassist.characters.Feature;
import com.eveassist.characters.internal.linking.CharacterService;
import com.eveassist.esi.CharacterColony;
import com.eveassist.esi.ColonyPin;
import com.eveassist.esi.EsiClient;
import com.eveassist.esi.EsiResult;
import com.eveassist.identity.Viewer;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.ThreadLocalRandom;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.jdbc.core.simple.JdbcClient;

class ColonyPollerIT extends IntegrationTest {

    private static final long PLANET = 40000001L;
    private static final Instant STARTED = Instant.parse("2026-12-27T23:48:38Z");

    @Autowired
    ColonyPoller poller;
    @Autowired
    CharacterService characters;
    @Autowired
    com.eveassist.identity.internal.AccountData accountData;
    @Autowired
    JdbcClient jdbc;

    private Viewer owner;
    private UUID character;
    private long eveId;

    @BeforeEach
    void setUp() {
        jdbc.sql("DELETE FROM account_feature WHERE feature = 'PLANETARY'").update();
        jdbc.sql("DELETE FROM planetary_fetch").update();
        owner = viewerFor(newSub());
        eveId = ThreadLocalRandom.current().nextLong(1_000_000_000L, 2_000_000_000L);
        character = character(EsiClient.PLANETS_SCOPE);
        characters.setFeature(owner, Feature.PLANETARY, true);
        esiHasColony();
        esiHasExtractor(STARTED, 9897);
    }

    private UUID character(String scope) {
        var id = UUID.randomUUID();
        jdbc.sql("""
                INSERT INTO character (public_id, owner_account_id, eve_character_id, name, owner_hash, scopes)
                VALUES (?, ?, ?, 'Colony Alt', 'hash', ?::text[])""")
                .params(id, owner.accountId().value(), eveId, "{" + scope + "}").update();
        return id;
    }

    private void esiHasColony() {
        esi.colonies(eveId, EsiResult.updated(List.of(new CharacterColony(30000142, PLANET, "barren", 5, 2,
                STARTED)), Instant.now()));
    }

    private void esiHasExtractor(Instant installed, int quantity) {
        esi.colony(eveId, PLANET, EsiResult.updated(List.of(
                new ColonyPin(1, 2848, null, installed, installed, installed.plus(4, ChronoUnit.DAYS),
                        new ColonyPin.Extractor(2308, 3600, quantity,
                                List.of(new ColonyPin.Head(0, 1.65, 0.95), new ColonyPin.Head(1, 1.74, 1.01)), 0.02), List.of()),
                new ColonyPin(2, 2471, 129, installed, null, null, null,
                        List.of(new ColonyPin.Content(2308, 4200)))), Instant.now()));
    }

    private void pollAgain() {
        jdbc.sql("UPDATE planetary_fetch SET next_read_at = now() - interval '1 second'").update();
        poller.pollDue();
    }

    private long count(String table) {
        return jdbc.sql("SELECT count(*) FROM " + table + " WHERE character_id = ?").param(character)
                .query(Long.class).single();
    }

    @Test
    void storesTheColonyItsBuildingsAndTheProgram() {
        poller.pollDue();

        assertThat(count("planetary_colony")).isEqualTo(1);
        assertThat(count("planetary_pin")).isEqualTo(2);
        assertThat(count("planetary_extractor_program")).isEqualTo(1);
    }

    @Test
    void keepsWhereEachHeadOfAProgramWasAndReadingAgainDoesNotAddMore() {
        poller.pollDue();
        pollAgain();

        assertThat(jdbc.sql("""
                SELECT latitude FROM planetary_extractor_head WHERE character_id = ? ORDER BY head_id""")
                .param(character).query(Double.class).list()).containsExactly(1.65, 1.74);
    }

    @Test
    void keepsWhatABuildingHoldsAsLastRead() {
        poller.pollDue();
        pollAgain();

        assertThat(jdbc.sql("SELECT amount FROM planetary_pin_content WHERE character_id = ?").param(character)
                .query(Long.class).list()).containsExactly(4200L);
    }

    @Test
    void aRestartedExtractorAddsAProgramAndKeepsTheOldOne() {
        poller.pollDue();
        pollAgain();
        esiHasExtractor(STARTED.plus(4, ChronoUnit.DAYS), 9110);
        pollAgain();

        assertThat(jdbc.sql("""
                SELECT qty_per_cycle FROM planetary_extractor_program WHERE character_id = ? ORDER BY install_time""")
                .param(character).query(Integer.class).list()).containsExactly(9897, 9110);
        assertThat(count("planetary_pin")).isEqualTo(2);
    }

    @Test
    void aColonyThatIsGoneKeepsItsPrograms() {
        poller.pollDue();
        esi.colonies(eveId, EsiResult.updated(List.of(), Instant.now()));
        pollAgain();

        assertThat(count("planetary_colony")).isZero();
        assertThat(count("planetary_pin")).isZero();
        assertThat(count("planetary_extractor_program")).isEqualTo(1);
    }

    @Test
    void unchangedAnswersKeepWhatIsStored() {
        poller.pollDue();
        esi.colonies(eveId, EsiResult.unchanged(Instant.now()));
        pollAgain();

        assertThat(count("planetary_pin")).isEqualTo(2);
    }

    @Test
    void anUnchangedReadCountsAsARead() {
        poller.pollDue();
        jdbc.sql("UPDATE planetary_fetch SET list_read_at = now() - interval '1 hour' WHERE character_id = ?")
                .param(character).update();
        esi.colonies(eveId, EsiResult.unchanged(Instant.now()));
        pollAgain();

        assertThat(jdbc.sql("""
                SELECT list_read_at > now() - interval '1 minute' FROM planetary_fetch WHERE character_id = ?""")
                .param(character).query(Boolean.class).single()).isTrue();
    }

    @Test
    void aCharacterIsNotAskedAgainBeforeItIsDue() {
        poller.pollDue();
        poller.pollDue();

        assertThat(esi.coloniesAsked()).containsExactly(eveId);
    }

    @Test
    void nothingIsReadWithoutTheFeatureOrTheScope() {
        jdbc.sql("UPDATE character SET scopes = '{}' WHERE public_id = ?").param(character).update();
        poller.pollDue();
        jdbc.sql("UPDATE character SET scopes = ?::text[] WHERE public_id = ?")
                .params("{" + EsiClient.PLANETS_SCOPE + "}", character).update();
        characters.setFeature(owner, Feature.PLANETARY, false);
        poller.pollDue();

        assertThat(esi.coloniesAsked()).isEmpty();
    }

    @Test
    void turningTrackingOffDeletesColoniesAndPrograms() {
        poller.pollDue();

        characters.setFeature(owner, Feature.PLANETARY, false);

        assertThat(count("planetary_fetch")).isZero();
        assertThat(count("planetary_colony")).isZero();
        assertThat(count("planetary_extractor_program")).isZero();
        assertThat(count("planetary_extractor_head")).isZero();
    }

    @Test
    void removingTheCharacterLeavesNothing() {
        poller.pollDue();

        characters.remove(owner, character);

        assertThat(count("planetary_fetch")).isZero();
        assertThat(count("planetary_extractor_program")).isZero();
    }

    @Test
    void theExportHoldsTheProgramsOfTheAccountOnly() {
        poller.pollDue();

        var mine = accountData.export(accounts.findByKeycloakSub(sub()).orElseThrow()).get("extractorPrograms");

        assertThat(mine.toString()).contains("Colony Alt", "9897", "2026-12-27T23:48:38Z", "headPositions", "1.74");
    }

    private String sub() {
        return jdbc.sql("SELECT keycloak_sub FROM account WHERE public_id = ?").param(owner.accountId().value())
                .query(String.class).single();
    }
}
