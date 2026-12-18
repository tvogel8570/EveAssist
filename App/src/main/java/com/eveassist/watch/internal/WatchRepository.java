package com.eveassist.watch.internal;

import java.time.Instant;
import java.util.Collection;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;

/** The switches. A method takes a character's public id, which the caller must first have found among the viewer's own. */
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

    /** Deletes the consent and, by cascade, the character's rules and waiting alerts. */
    public void withdraw(UUID characterId) {
        jdbc.sql("DELETE FROM watch_consent WHERE character_id = ?").param(characterId).update();
    }

    public Optional<Instant> consentedAt(UUID characterId) {
        return jdbc.sql("SELECT turned_on_at FROM watch_consent WHERE character_id = ?").param(characterId)
                .query((rs, row) -> rs.getTimestamp(1).toInstant()).optional();
    }

    public Optional<Instant> lastReadAt(UUID characterId) {
        return jdbc.sql("SELECT last_read_at FROM watch_character_state WHERE character_id = ? AND last_read_at IS NOT NULL")
                .param(characterId).query((rs, row) -> rs.getTimestamp(1).toInstant()).optional();
    }

    /** Of these characters, those with the switch on, and since when. */
    public Map<UUID, Instant> turnedOn(Collection<UUID> characterIds) {
        var found = new LinkedHashMap<UUID, Instant>();
        if (!characterIds.isEmpty()) {
            jdbc.sql("SELECT character_id, turned_on_at FROM watch_consent WHERE character_id IN (:ids)")
                    .param("ids", List.copyOf(characterIds))
                    .query(rs -> {
                        found.put(rs.getObject(1, UUID.class), rs.getTimestamp(2).toInstant());
                    });
        }
        return found;
    }
}
