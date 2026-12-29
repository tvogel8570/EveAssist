package com.eveassist.planetary.internal.persistence;

import com.eveassist.identity.Viewer;
import java.time.Instant;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.stream.Collectors;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;

/** A viewer's own stored colonies. The background read writes them (see {@code internal.background}). */
@Repository
public class ColonyRepository {

    public record Colony(UUID characterId, long planetId, int solarSystemId, String planetType, Instant lastUpdate) {
    }

    /** A building. The extractor's fields are null for anything else, and for an extractor never started. */
    public record Pin(UUID characterId, long planetId, Integer schematicId, Integer productTypeId, Integer cycleSeconds,
            Integer quantityPerCycle, Instant installed, Instant expires, Instant lastCycleStart) {
    }

    /** Units of one type that a colony holds, over all its buildings. */
    public record Stored(UUID characterId, long planetId, int typeId, long amount) {
    }

    /** What the last read of a character said: whether its colonies were ever listed, and what went wrong. */
    public record Read(boolean listed, Instant readAt, String problem) {
    }

    private final JdbcClient jdbc;

    ColonyRepository(JdbcClient jdbc) {
        this.jdbc = jdbc;
    }

    public List<Colony> colonies(Viewer viewer) {
        return jdbc.sql("""
                SELECT c.* FROM planetary_colony c JOIN planetary_fetch f ON f.character_id = c.character_id
                WHERE f.account_id = :account""")
                .param("account", viewer.accountId().value())
                .query((rs, n) -> new Colony(rs.getObject("character_id", UUID.class), rs.getLong("planet_id"),
                        rs.getInt("solar_system_id"), rs.getString("planet_type"),
                        instant(rs.getObject("last_update", OffsetDateTime.class))))
                .list();
    }

    public List<Pin> pins(Viewer viewer) {
        return jdbc.sql("""
                SELECT p.* FROM planetary_pin p JOIN planetary_fetch f ON f.character_id = p.character_id
                WHERE f.account_id = :account""")
                .param("account", viewer.accountId().value())
                .query((rs, n) -> new Pin(rs.getObject("character_id", UUID.class), rs.getLong("planet_id"),
                        rs.getObject("schematic_id", Integer.class), rs.getObject("product_type_id", Integer.class),
                        rs.getObject("cycle_time", Integer.class), rs.getObject("qty_per_cycle", Integer.class),
                        instant(rs.getObject("install_time", OffsetDateTime.class)),
                        instant(rs.getObject("expiry_time", OffsetDateTime.class)),
                        instant(rs.getObject("last_cycle_start", OffsetDateTime.class))))
                .list();
    }

    public List<Stored> stored(Viewer viewer) {
        return jdbc.sql("""
                SELECT s.character_id, s.planet_id, s.type_id, sum(s.amount) AS amount
                FROM planetary_pin_content s JOIN planetary_fetch f ON f.character_id = s.character_id
                WHERE f.account_id = :account GROUP BY s.character_id, s.planet_id, s.type_id""")
                .param("account", viewer.accountId().value())
                .query((rs, n) -> new Stored(rs.getObject("character_id", UUID.class), rs.getLong("planet_id"),
                        rs.getInt("type_id"), rs.getLong("amount")))
                .list();
    }

    public Map<UUID, Read> reads(Viewer viewer) {
        return jdbc.sql("""
                SELECT character_id, list_read_at, problem FROM planetary_fetch
                WHERE account_id = :account""")
                .param("account", viewer.accountId().value())
                .query((rs, n) -> Map.entry(rs.getObject(1, UUID.class), new Read(rs.getObject(2) != null,
                        instant(rs.getObject(2, OffsetDateTime.class)), rs.getString(3))))
                .list().stream().collect(Collectors.toMap(Map.Entry::getKey, Map.Entry::getValue));
    }

    /**
     * Makes the viewer's characters due, for the next look of the background read. Only those read without a problem
     * before {@code readBefore}, so that a colony is never asked for again inside ESI's cache time.
     */
    public void queueRead(Viewer viewer, Instant readBefore) {
        jdbc.sql("""
                UPDATE planetary_fetch SET next_read_at = now()
                WHERE account_id = :account AND problem IS NULL AND list_read_at < :before""")
                .param("account", viewer.accountId().value())
                .param("before", readBefore.atOffset(ZoneOffset.UTC))
                .update();
    }

    /**
     * Makes one of the viewer's characters due now, on the same terms as {@link #queueRead}.
     *
     * @return false when it is not the viewer's, was read too recently, or has a problem that is retried by itself
     */
    public boolean queueRead(Viewer viewer, UUID characterId, Instant now, Instant readBefore) {
        return jdbc.sql("""
                UPDATE planetary_fetch SET next_read_at = :now
                WHERE account_id = :account AND character_id = :character AND problem IS NULL
                    AND list_read_at < :before""")
                .param("account", viewer.accountId().value())
                .param("character", characterId)
                .param("now", now.atOffset(ZoneOffset.UTC))
                .param("before", readBefore.atOffset(ZoneOffset.UTC))
                .update() > 0;
    }

    private static Instant instant(OffsetDateTime time) {
        return time == null ? null : time.toInstant();
    }
}
