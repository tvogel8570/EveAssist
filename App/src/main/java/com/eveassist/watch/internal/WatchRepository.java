package com.eveassist.watch.internal;

import com.eveassist.secrets.SealedSecret;
import java.time.Instant;
import java.util.Collection;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;

/**
 * Consent and destinations. A method takes a character's public id, which the caller must first have found among the
 * viewer's own characters.
 */
@Repository
public class WatchRepository {

    private final JdbcClient jdbc;

    WatchRepository(JdbcClient jdbc) {
        this.jdbc = jdbc;
    }

    public void consent(UUID characterId) {
        jdbc.sql("INSERT INTO watch_consent (character_id) VALUES (?) ON CONFLICT (character_id) DO NOTHING")
                .param(characterId).update();
    }

    /** Deletes the consent and, by cascade, the destination and everything else stored for watching the character. */
    public void withdraw(UUID characterId) {
        jdbc.sql("DELETE FROM watch_consent WHERE character_id = ?").param(characterId).update();
    }

    /** Every character with the switch on, for admin pages. */
    public List<UUID> consented() {
        return jdbc.sql("SELECT character_id FROM watch_consent").query((rs, row) -> rs.getObject(1, UUID.class)).list();
    }

    public Optional<Instant> consentedAt(UUID characterId) {
        return jdbc.sql("SELECT turned_on_at FROM watch_consent WHERE character_id = ?").param(characterId)
                .query((rs, row) -> rs.getTimestamp(1).toInstant()).optional();
    }

    public void saveDestination(UUID characterId, ServiceType service) {
        jdbc.sql("""
                INSERT INTO watch_destination (character_id, service) VALUES (?, ?)
                ON CONFLICT (character_id) DO UPDATE SET service = excluded.service, updated_at = now()""")
                .params(characterId, service.name()).update();
    }

    public void saveSecret(UUID characterId, String name, SealedSecret secret) {
        jdbc.sql("""
                INSERT INTO watch_destination_setting (character_id, name, ciphertext, nonce, key_id)
                VALUES (?, ?, ?, ?, ?)
                ON CONFLICT (character_id, name) DO UPDATE SET value = NULL, ciphertext = excluded.ciphertext,
                    nonce = excluded.nonce, key_id = excluded.key_id""")
                .params(characterId, name, secret.ciphertext(), secret.nonce(), secret.keyId()).update();
    }

    public Optional<SealedSecret> secret(UUID characterId, String name) {
        return jdbc.sql("""
                SELECT ciphertext, nonce, key_id FROM watch_destination_setting
                WHERE character_id = ? AND name = ? AND ciphertext IS NOT NULL""")
                .params(characterId, name)
                .query((rs, row) -> new SealedSecret(rs.getBytes(1), rs.getBytes(2), rs.getString(3))).optional();
    }

    /** What may be shown or exported about each of these characters that has the switch on. Never a secret. */
    public Map<UUID, Stored> stored(Collection<UUID> characterIds) {
        var found = new LinkedHashMap<UUID, Stored>();
        if (characterIds.isEmpty()) {
            return found;
        }
        jdbc.sql("""
                SELECT c.character_id, c.turned_on_at, d.service,
                       (SELECT count(*) FROM watch_destination_setting s
                        WHERE s.character_id = c.character_id AND s.ciphertext IS NOT NULL) AS secrets
                FROM watch_consent c LEFT JOIN watch_destination d USING (character_id)
                WHERE c.character_id IN (:ids)""")
                .param("ids", List.copyOf(characterIds))
                .query(rs -> {
                    var service = rs.getString("service");
                    found.put(rs.getObject("character_id", UUID.class),
                            new Stored(rs.getTimestamp("turned_on_at").toInstant(),
                                    service == null ? null : ServiceType.valueOf(service), rs.getInt("secrets") > 0));
                });
        return found;
    }

    /** A watched character's destination, without its secrets: only whether one is saved. */
    public record Stored(Instant turnedOnAt, ServiceType service, boolean secretSaved) {
    }
}
