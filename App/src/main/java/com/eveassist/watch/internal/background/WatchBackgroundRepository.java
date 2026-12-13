package com.eveassist.watch.internal.background;

import com.eveassist.secrets.SealedSecret;
import com.eveassist.watch.internal.LinkTemplate;
import com.eveassist.watch.internal.Ping;
import java.time.Instant;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.util.List;
import java.util.UUID;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;
import org.springframework.transaction.annotation.Transactional;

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

    /** A rule with alerts waiting, and what sending them needs. */
    record SendRule(long key, UUID characterId, String service, SealedSecret token, String channel, Ping ping,
            List<LinkTemplate> links, boolean missed) {
    }

    /** An alert that has not been accepted yet. */
    record Waiting(long id, String type, Instant notifiedAt, String body, int attempts, Instant nextAttemptAt) {
    }

    /** Active rules with a saved token whose oldest waiting alert is due. */
    List<SendRule> rulesToSend(Instant now) {
        return jdbc.sql("""
                SELECT r.id, r.character_id, d.service, s.ciphertext, s.nonce, s.key_id, r.channel, r.ping,
                       r.missed_note
                FROM watch_rule r
                JOIN watch_destination d ON d.character_id = r.character_id
                JOIN watch_destination_setting s ON s.character_id = r.character_id AND s.name = 'token'
                JOIN LATERAL (SELECT next_attempt_at FROM watch_delivery w
                              WHERE w.rule_id = r.id AND w.state = 'WAITING'
                              ORDER BY w.notification_id LIMIT 1) oldest ON true
                WHERE r.state = 'ACTIVE' AND oldest.next_attempt_at <= :now
                ORDER BY r.id""")
                .param("now", at(now))
                .query((rs, row) -> new SendRule(rs.getLong(1), rs.getObject(2, UUID.class), rs.getString(3),
                        new SealedSecret(rs.getBytes(4), rs.getBytes(5), rs.getString(6)), rs.getString(7),
                        Ping.valueOf(rs.getString(8)), links(rs.getLong(1)), rs.getBoolean(9)))
                .list();
    }

    private List<LinkTemplate> links(long rule) {
        return jdbc.sql("SELECT label, url FROM watch_rule_link WHERE rule_id = ? ORDER BY position").param(rule)
                .query((rs, row) -> new LinkTemplate(rs.getString(1), rs.getString(2))).list();
    }

    List<Waiting> waiting(long rule, int most) {
        return jdbc.sql("""
                SELECT id, type, notified_at, body, attempts, next_attempt_at FROM watch_delivery
                WHERE rule_id = ? AND state = 'WAITING' ORDER BY notification_id LIMIT ?""")
                .params(rule, most)
                .query((rs, row) -> new Waiting(rs.getLong(1), rs.getString(2), rs.getTimestamp(3).toInstant(),
                        rs.getString(4), rs.getInt(5), rs.getTimestamp(6).toInstant()))
                .list();
    }

    /** Marks an alert accepted, drops its text and clears the rule's failure. */
    @Transactional
    public void sent(long rule, long delivery, Instant at) {
        jdbc.sql("""
                UPDATE watch_delivery SET state = 'SENT', body = NULL, sent_at = ?, attempts = attempts + 1
                WHERE id = ?""").params(at(at), delivery).update();
        jdbc.sql("UPDATE watch_rule SET failing_since = NULL, last_error = NULL, missed_note = false WHERE id = ?")
                .param(rule).update();
    }

    void retryAt(long delivery, Instant at) {
        jdbc.sql("UPDATE watch_delivery SET attempts = attempts + 1, next_attempt_at = ? WHERE id = ?")
                .params(at(at), delivery).update();
    }

    /** Records the failure and says since when the rule has been failing. */
    Instant failing(long rule, Instant now, String problem) {
        return jdbc.sql("""
                UPDATE watch_rule SET failing_since = COALESCE(failing_since, ?), last_error = ? WHERE id = ?
                RETURNING failing_since""")
                .params(at(now), problem, rule)
                .query((rs, row) -> rs.getTimestamp(1).toInstant()).optional().orElse(now);
    }

    void stop(long rule) {
        jdbc.sql("UPDATE watch_rule SET state = 'STOPPED' WHERE id = ?").param(rule).update();
    }

    static OffsetDateTime at(Instant instant) {
        return OffsetDateTime.ofInstant(instant, ZoneOffset.UTC);
    }
}
