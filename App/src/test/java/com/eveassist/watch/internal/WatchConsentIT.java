package com.eveassist.watch.internal;

import static org.assertj.core.api.Assertions.assertThat;

import com.eveassist.IntegrationTest;
import com.eveassist.characters.CharacterScopeSource;
import com.eveassist.identity.Viewer;
import com.eveassist.secrets.SecretCipher;
import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.jdbc.core.simple.JdbcClient;

class WatchConsentIT extends IntegrationTest {

    @Autowired
    WatchConsentService service;
    @Autowired
    com.eveassist.characters.internal.linking.CharacterLinking linking;
    @Autowired
    WatchRepository repository;
    @Autowired
    CharacterScopeSource scopes;
    @Autowired
    WatchAccountData export;
    @Autowired
    SecretCipher cipher;
    @Autowired
    JdbcClient jdbc;

    private Viewer viewer;
    private UUID character;

    @BeforeEach
    void setUp() {
        viewer = viewerFor(newSub());
        character = character(viewer.accountId().value());
    }

    private UUID character(UUID account) {
        var id = UUID.randomUUID();
        jdbc.sql("""
                INSERT INTO character (public_id, owner_account_id, eve_character_id, name, owner_hash, scopes)
                VALUES (?, ?, ?, 'Alt', 'hash', '{}')""")
                .params(id, account, Math.abs(id.getLeastSignificantBits() % 1_000_000_000L)).update();
        return id;
    }

    @Test
    void theTokenIsStoredEncryptedAndOnlyForACharacterWithTheSwitchOn() {
        assertThat(service.saveSlackToken(viewer, character, "xoxb-secret"))
                .isEqualTo(WatchConsentService.Result.NOT_TURNED_ON);
        service.turnOn(viewer, character);

        assertThat(service.saveSlackToken(viewer, character, "  xoxb-secret ")).isEqualTo(WatchConsentService.Result.DONE);

        var stored = repository.secret(character, "token").orElseThrow();
        assertThat(new String(stored.ciphertext())).doesNotContain("xoxb");
        assertThat(cipher.decrypt(WatchConsentService.context(character, "token"), stored)).isEqualTo("xoxb-secret");
        assertThat(service.status(viewer, character)).contains(new WatchConsentService.Status(true, true));
    }

    @Test
    void anEmptyTokenOrOneWithSpacesIsRefused() {
        service.turnOn(viewer, character);

        assertThat(service.saveSlackToken(viewer, character, " ")).isEqualTo(WatchConsentService.Result.INVALID_TOKEN);
        assertThat(service.saveSlackToken(viewer, character, "two words"))
                .isEqualTo(WatchConsentService.Result.INVALID_TOKEN);
        assertThat(repository.secret(character, "token")).isEmpty();
    }

    @Test
    void anotherAccountCanNeitherSeeNorChangeACharactersSwitch() {
        var other = viewerFor(newSub());
        service.turnOn(viewer, character);

        assertThat(service.status(other, character)).isEmpty();
        assertThat(service.turnOff(other, character)).isEqualTo(WatchConsentService.Result.NOT_FOUND);
        assertThat(service.saveSlackToken(other, character, "xoxb-x")).isEqualTo(WatchConsentService.Result.NOT_FOUND);
        assertThat(repository.consentedAt(character)).isPresent();
    }

    @Test
    void turningTheSwitchOffDeletesTheToken() {
        service.turnOn(viewer, character);
        service.saveSlackToken(viewer, character, "xoxb-secret");

        service.turnOff(viewer, character);

        assertThat(repository.secret(character, "token")).isEmpty();
        assertThat(service.status(viewer, character)).contains(new WatchConsentService.Status(false, false));
    }

    @Test
    void onlyACharacterWithTheSwitchOnNeedsTheNotificationScope() {
        assertThat(scopes.extraScopes(character)).isEmpty();

        service.turnOn(viewer, character);

        assertThat(scopes.extraScopes(character)).contains("esi-characters.read_notifications.v1",
                "esi-universe.read_structures.v1");
    }

    @Test
    void theExportNamesTheCharacterAndNeverTheToken() {
        service.turnOn(viewer, character);
        service.saveSlackToken(viewer, character, "xoxb-secret");

        var rows = export.sections(viewer.accountId()).get("attackWatch");

        assertThat(rows).hasSize(1);
        assertThat(rows.getFirst()).containsEntry("character", "Alt").containsEntry("tokenSaved", true);
        assertThat(List.copyOf(rows.getFirst().values()).toString()).doesNotContain("xoxb");
    }

    @Test
    void linkingAsksForTheWatchScopesOnlyForTheViewersOwnCharacterWithTheSwitchOn() {
        service.turnOn(viewer, character);

        assertThat(linking.start(viewer, character).orElseThrow().authorizeUrl()).contains("read_notifications");
        assertThat(linking.start(viewer, null)).isEmpty();
        assertThat(linking.start(viewerFor(newSub()), character)).isEmpty();
    }
}
