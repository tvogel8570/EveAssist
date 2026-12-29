package com.eveassist.trading.internal.background;

import java.sql.Timestamp;
import java.time.Instant;
import java.util.HashSet;
import java.util.Set;
import java.util.UUID;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;

/**
 * Which characters are switched on and when each is next due. Only the background tasks of this package may use it
 * (checked by the architecture tests).
 */
@Repository
class TradingBackgroundRepository {

    private final JdbcClient jdbc;

    TradingBackgroundRepository(JdbcClient jdbc) {
        this.jdbc = jdbc;
    }

    /** The characters to be read also with nobody signed in. */
    Set<UUID> switchedOn() {
        return new HashSet<>(jdbc.sql("SELECT character_id FROM trading_consent")
                .query((rs, row) -> rs.getObject(1, UUID.class)).list());
    }

    /** The characters whose next read is still to come. */
    Set<UUID> notDue(Instant now) {
        return new HashSet<>(jdbc.sql("SELECT character_id FROM trading_poll_state WHERE next_poll_at > :now")
                .param("now", Timestamp.from(now))
                .query((rs, row) -> rs.getObject(1, UUID.class)).list());
    }

    void next(UUID characterId, Instant at) {
        jdbc.sql("""
                INSERT INTO trading_poll_state (character_id, next_poll_at)
                SELECT public_id, ? FROM character WHERE public_id = ?
                ON CONFLICT (character_id) DO UPDATE SET next_poll_at = excluded.next_poll_at""")
                .params(Timestamp.from(at), characterId).update();
    }
}
