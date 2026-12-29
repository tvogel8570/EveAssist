package com.eveassist.trading.internal;

import java.util.Collection;
import java.util.HashSet;
import java.util.Set;
import java.util.UUID;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;

/** A character's switch for background collection. A caller passes only ids of the viewer's own characters. */
@Repository
public class TradingConsentRepository {

    private final JdbcClient jdbc;

    TradingConsentRepository(JdbcClient jdbc) {
        this.jdbc = jdbc;
    }

    public void turnOn(UUID characterId) {
        jdbc.sql("INSERT INTO trading_consent (character_id) VALUES (?) ON CONFLICT DO NOTHING").param(characterId).update();
    }

    /** Stops the collection. What was collected stays. */
    public void turnOff(UUID characterId) {
        jdbc.sql("DELETE FROM trading_consent WHERE character_id = ?").param(characterId).update();
    }

    public Set<UUID> turnedOn(Collection<UUID> characterIds) {
        return new HashSet<>(jdbc.sql("SELECT character_id FROM trading_consent WHERE character_id = ANY(:ids)")
                .param("ids", characterIds.toArray(UUID[]::new))
                .query((rs, row) -> rs.getObject(1, UUID.class)).list());
    }
}
