package com.eveassist.watch.internal.background;

import java.time.Instant;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.util.List;
import java.util.UUID;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;

/**
 * The attack watch's reads and writes with nobody signed in, the one exception to the viewer rules (see
 * code-structure.md, Work with no signed-in person). Only this package may use it, which the architecture tests check.
 */
@Repository
public class WatchBackgroundRepository {

    /** A rule as polling needs it. */
    record PollRule(long key, List<String> types, Instant createdAt, Long queuedUpTo) {
    }

    private final JdbcClient jdbc;

    WatchBackgroundRepository(JdbcClient jdbc) {
        this.jdbc = jdbc;
    }

    /** Characters that have a rule and a saved token, and whose next poll is due. */
    List<UUID> due(Instant now) {
        return jdbc.sql("""
                SELECT c.character_id FROM watch_consent c
                LEFT JOIN watch_character_state s USING (character_id)
                WHERE (s.next_poll_at IS NULL OR s.next_poll_at <= :now)
                  AND EXISTS (SELECT 1 FROM watch_rule r WHERE r.character_id = c.character_id)
                  AND EXISTS (SELECT 1 FROM watch_destination_setting d
                              WHERE d.character_id = c.character_id AND d.ciphertext IS NOT NULL)""")
                .param("now", at(now))
                .query((rs, row) -> rs.getObject(1, UUID.class)).list();
    }

    boolean readPending(UUID characterId) {
        return jdbc.sql("SELECT read_pending FROM watch_character_state WHERE character_id = ?").param(characterId)
                .query(Boolean.class).optional().orElse(false);
    }

    void saveState(UUID characterId, Instant nextPollAt, boolean readPending) {
        jdbc.sql("""
                INSERT INTO watch_character_state (character_id, next_poll_at, read_pending) VALUES (?, ?, ?)
                ON CONFLICT (character_id) DO UPDATE SET next_poll_at = excluded.next_poll_at,
                    read_pending = excluded.read_pending""")
                .params(characterId, at(nextPollAt), readPending).update();
    }

    /** The character's rules, locked until the transaction ends so that two polls cannot both queue. */
    List<PollRule> rules(UUID characterId) {
        return jdbc.sql("""
                SELECT id, types, created_at, queued_up_to FROM watch_rule WHERE character_id = ? ORDER BY id
                FOR UPDATE""")
                .param(characterId)
                .query((rs, row) -> new PollRule(rs.getLong(1), List.of((String[]) rs.getArray(2).getArray()),
                        rs.getTimestamp(3).toInstant(), rs.getObject(4, Long.class)))
                .list();
    }

    void queue(long rule, long notificationId, String type, Instant notifiedAt, String body) {
        jdbc.sql("""
                INSERT INTO watch_delivery (rule_id, notification_id, type, notified_at, body)
                VALUES (?, ?, ?, ?, ?) ON CONFLICT (rule_id, notification_id) DO NOTHING""")
                .params(rule, notificationId, type, at(notifiedAt), body).update();
    }

    void advance(long rule, long queuedUpTo, boolean missed) {
        jdbc.sql("UPDATE watch_rule SET queued_up_to = ?, missed_note = missed_note OR ? WHERE id = ?")
                .params(queuedUpTo, missed, rule).update();
    }

    static OffsetDateTime at(Instant instant) {
        return OffsetDateTime.ofInstant(instant, ZoneOffset.UTC);
    }
}
