package com.eveassist.watch.internal;

import static org.assertj.core.api.Assertions.assertThat;

import com.eveassist.IntegrationTest;
import com.eveassist.identity.Viewer;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.jdbc.core.simple.JdbcClient;

class RuleAdminIT extends IntegrationTest {

    @Autowired
    RuleAdminService admins;
    @Autowired
    WatchConsentService consent;
    @Autowired
    WatchAccountData export;
    @Autowired
    JdbcClient jdbc;

    private Viewer admin;
    private Viewer owner;
    private UUID character;

    private static final RuleRepository.Settings SETTINGS = new RuleRepository.Settings(
            Set.of(AlertType.POCO_ATTACKED, AlertType.STRUCTURE_FUEL), Ping.EVERYONE, "#alerts",
            List.of(new LinkTemplate("zKillboard", "https://zkillboard.com/system/{systemId}/")));

    @BeforeEach
    void setUp() {
        admin = viewerFor(newSub());
        owner = viewerFor(newSub());
        character = UUID.randomUUID();
        jdbc.sql("""
                INSERT INTO character (public_id, owner_account_id, eve_character_id, name, owner_hash, scopes)
                VALUES (?, ?, ?, 'Watched Alt', 'hash', '{}')""")
                .params(character, owner.accountId().value(),
                        Math.abs(character.getLeastSignificantBits() % 1_000_000_000L)).update();
    }

    private RuleAdminService.Watched watched() {
        return admins.watched(admin).stream().filter(w -> w.characterId().equals(character)).findFirst().orElseThrow();
    }

    private List<String> audited() {
        return jdbc.sql("SELECT action FROM admin_audit WHERE account_id = ? ORDER BY id")
                .param(owner.accountId().value()).query(String.class).list();
    }

    @Test
    void aRuleCannotBeMadeForACharacterWhoseUserHasNotAgreed() {
        assertThat(admins.create(admin, character, SETTINGS)).isEqualTo(RuleAdminService.Result.NOT_FOUND);
        assertThat(admins.watched(admin)).noneMatch(w -> w.characterId().equals(character));
        assertThat(audited()).isEmpty();
    }

    @Test
    void createsChangesAndDeletesARuleAndRecordsEachInTheAuditLog() {
        consent.turnOn(owner, character);

        assertThat(admins.create(admin, character, SETTINGS)).isEqualTo(RuleAdminService.Result.DONE);
        var rule = watched().rules().getFirst();
        assertThat(rule.settings()).isEqualTo(SETTINGS);
        assertThat(watched().tokenSaved()).isFalse();
        assertThat(watched().characterName()).isEqualTo("Watched Alt");

        var quiet = new RuleRepository.Settings(Set.of(AlertType.POCO_REINFORCED), Ping.NONE, "#quiet", List.of());
        assertThat(admins.update(admin, rule.id(), quiet)).isEqualTo(RuleAdminService.Result.DONE);
        assertThat(watched().rules().getFirst().settings()).isEqualTo(quiet);
        assertThat(admins.startAgain(admin, rule.id())).isEqualTo(RuleAdminService.Result.DONE);
        assertThat(admins.delete(admin, rule.id())).isEqualTo(RuleAdminService.Result.DONE);

        assertThat(watched().rules()).isEmpty();
        assertThat(audited()).containsExactly("ALERT_RULE_CREATED", "ALERT_RULE_CHANGED", "ALERT_RULE_STARTED_AGAIN",
                "ALERT_RULE_DELETED");
    }

    @Test
    void refusesSettingsThatCouldNotBeSent() {
        consent.turnOn(owner, character);

        assertThat(admins.create(admin, character, new RuleRepository.Settings(Set.of(), Ping.NONE, "#a", List.of())))
                .isEqualTo(RuleAdminService.Result.INVALID_TYPES);
        assertThat(admins.create(admin, character, new RuleRepository.Settings(SETTINGS.types(), Ping.NONE, "two words",
                List.of()))).isEqualTo(RuleAdminService.Result.INVALID_CHANNEL);
        assertThat(admins.create(admin, character, new RuleRepository.Settings(SETTINGS.types(), Ping.NONE, "#a",
                List.of(new LinkTemplate("x", "http://example.com/{systemId}")))))
                .isEqualTo(RuleAdminService.Result.INVALID_LINK);
    }

    @Test
    void theOwnersExportHasTheRulesAndTurningTheSwitchOffDeletesThem() {
        consent.turnOn(owner, character);
        admins.create(admin, character, SETTINGS);

        assertThat(export.sections(owner.accountId()).get("attackWatch").toString())
                .contains("StructureFuelAlert").contains("#alerts");

        consent.turnOff(owner, character);
        consent.turnOn(owner, character);

        assertThat(watched().rules()).isEmpty();
    }

    @Test
    void anAuditEntryStaysWhenTheAccountIsDeleted() {
        consent.turnOn(owner, character);
        admins.create(admin, character, SETTINGS);

        jdbc.sql("DELETE FROM account WHERE public_id = ?").param(owner.accountId().value()).update();

        assertThat(audited()).containsExactly("ALERT_RULE_CREATED");
    }
}
