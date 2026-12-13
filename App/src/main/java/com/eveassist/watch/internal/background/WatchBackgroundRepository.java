package com.eveassist.watch.internal.background;

import com.eveassist.secrets.SealedSecret;
import com.eveassist.watch.internal.Layout;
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

    /** Characters that have a rule and whose next poll is due. A rule always has a destination with a token. */
    List<UUID> due(Instant now) {
        return jdbc.sql("""
                SELECT c.character_id FROM watch_consent c
                LEFT JOIN watch_character_state s USING (character_id)
                WHERE (s.next_poll_at IS NULL OR s.next_poll_at <= :now)
                  AND EXISTS (SELECT 1 FROM watch_rule r WHERE r.character_id = c.character_id)""")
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

    /** Says that the notifications were read and kept. The state row is there already. */
    void readAt(UUID characterId, Instant now) {
        jdbc.sql("UPDATE watch_character_state SET last_read_at = ? WHERE character_id = ?")
                .params(at(now), characterId).update();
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
    record SendRule(long key, UUID characterId, UUID destinationId, String service, SealedSecret token, String channel,
            Ping ping, String intro, Layout layout, boolean missed) {
    }

    /** An alert that has not been accepted yet. */
    record Waiting(long id, String type, Instant notifiedAt, String body, int attempts, Instant nextAttemptAt) {
    }

    /** Active rules whose oldest waiting alert is due. */
    List<SendRule> rulesToSend(Instant now) {
        return jdbc.sql("""
                SELECT r.id, r.character_id, d.public_id, d.service, s.ciphertext, s.nonce, s.key_id, r.channel,
                       r.ping, r.intro, r.layout, r.missed_note
                FROM watch_rule r
                JOIN watch_destination d ON d.id = r.destination_id
                JOIN watch_destination_setting s ON s.destination_id = d.id AND s.name = 'token'
                JOIN LATERAL (SELECT next_attempt_at FROM watch_delivery w
                              WHERE w.rule_id = r.id AND w.state = 'WAITING'
                              ORDER BY w.notification_id LIMIT 1) oldest ON true
                WHERE r.state = 'ACTIVE' AND oldest.next_attempt_at <= :now
                ORDER BY r.id""")
                .param("now", at(now))
                .query((rs, row) -> new SendRule(rs.getLong(1), rs.getObject(2, UUID.class),
                        rs.getObject(3, UUID.class), rs.getString(4),
                        new SealedSecret(rs.getBytes(5), rs.getBytes(6), rs.getString(7)), rs.getString(8),
                        Ping.valueOf(rs.getString(9)), rs.getString(10), Layout.valueOf(rs.getString(11)),
                        rs.getBoolean(12)))
                .list();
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
