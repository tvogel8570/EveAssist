package com.eveassist.watch;

import com.eveassist.identity.Viewer;
import com.eveassist.watch.internal.AlertType;
import com.eveassist.watch.internal.Layout;
import com.eveassist.watch.internal.Ping;
import com.eveassist.watch.internal.RuleRepository;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ThreadLocalRandom;
import org.springframework.jdbc.core.simple.JdbcClient;

/** A linked character and rule settings, for the attack watch's tests. */
public final class WatchFixture {

    private WatchFixture() {
    }

    /** A character of the owner's that granted reading notifications. Returns its id. */
    public static UUID character(JdbcClient jdbc, Viewer owner, long eveId) {
        var id = UUID.randomUUID();
        jdbc.sql("""
                INSERT INTO character (public_id, owner_account_id, eve_character_id, name, owner_hash, scopes)
                VALUES (?, ?, ?, 'Watched Alt', 'hash', '{esi-characters.read_notifications.v1}')""")
                .params(id, owner.accountId().value(), eveId).update();
        return id;
    }

    public static long eveId() {
        return ThreadLocalRandom.current().nextLong(1_000_000_000L, 2_000_000_000L);
    }

    public static RuleRepository.Settings rule(UUID destination) {
        return new RuleRepository.Settings(Set.of(AlertType.POCO_ATTACKED, AlertType.STRUCTURE_UNDER_ATTACK),
                Ping.EVERYONE, destination, "#alerts", null, Layout.FULL);
    }
}
