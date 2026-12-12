package com.eveassist.inventory.internal;

import static org.assertj.core.api.Assertions.assertThat;

import com.eveassist.IntegrationTest;
import com.eveassist.characters.Feature;
import com.eveassist.identity.Viewer;
import java.time.Instant;
import java.util.UUID;
import java.util.concurrent.ThreadLocalRandom;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.jdbc.core.simple.JdbcClient;

/** A holder keeps the colour it was first given, whatever is linked or unlinked afterwards. */
class HolderColorsIT extends IntegrationTest {

    @Autowired
    HolderColors colors;

    @Autowired
    CorporationRepository corporations;

    @Autowired
    JdbcClient jdbc;

    private UUID character(Viewer viewer, Instant linkedAt) {
        var id = UUID.randomUUID();
        jdbc.sql("""
                INSERT INTO character (public_id, owner_account_id, eve_character_id, name, owner_hash, scopes, state, linked_at)
                VALUES (:id, :owner, :eve, 'Pilot', 'hash', :scopes, 'ACTIVE', :at)
                """)
                .param("id", id).param("owner", viewer.accountId().value())
                .param("eve", 2_000_000_000L + ThreadLocalRandom.current().nextInt(1_000_000_000))
                .param("scopes", new String[0]).param("at", java.sql.Timestamp.from(linkedAt)).update();
        return id;
    }

    private UUID corporation(Viewer viewer, String name) {
        return corporations.saveCorporation(viewer.accountId().value(),
                98_000_000L + ThreadLocalRandom.current().nextInt(1_000_000), name, Instant.now());
    }

    @Test
    void colourOfAHolderDoesNotShiftWhenAnotherIsLinkedOrUnlinked() {
        var viewer = viewerFor(newSub());
        jdbc.sql("INSERT INTO account_feature (owner_account_id, feature) VALUES (:o, :f)")
                .param("o", viewer.accountId().value()).param("f", Feature.CORPORATION_ASSETS.name()).update();
        var now = Instant.now();
        var first = character(viewer, now.minusSeconds(100));
        var acme = corporation(viewer, "Acme");
        var before = colors.of(viewer);
        assertThat(before).containsEntry(first, 0).containsEntry(acme, 1);

        // linked earlier than the first, and a corporation sorting before Acme: neither takes a place of an old holder
        var earlier = character(viewer, now.minusSeconds(200));
        var aardvark = corporation(viewer, "Aardvark");
        var after = colors.of(viewer);
        assertThat(after).containsEntry(first, 0).containsEntry(acme, 1);
        assertThat(after.get(earlier)).isEqualTo(2);
        assertThat(after.get(aardvark)).isEqualTo(3);

        // unlinking one leaves the others as they were, and a new holder takes the freed colour
        jdbc.sql("DELETE FROM character WHERE public_id = :id").param("id", first).update();
        var kept = colors.of(viewer);
        assertThat(kept).doesNotContainKey(first).containsEntry(acme, 1).containsEntry(earlier, 2)
                .containsEntry(aardvark, 3);
        var newest = character(viewer, now);
        assertThat(colors.of(viewer).get(newest)).isEqualTo(0);
    }

    @Test
    void moreHoldersThanColoursShareColours() {
        var viewer = viewerFor(newSub());
        var now = Instant.now();
        var ids = new java.util.ArrayList<UUID>();
        for (var i = 0; i < HolderColors.COLORS + 2; i++) {
            ids.add(character(viewer, now.plusSeconds(i)));
        }
        var result = colors.of(viewer);
        assertThat(result.values()).allMatch(c -> c >= 0 && c < HolderColors.COLORS);
        assertThat(result.get(ids.get(HolderColors.COLORS))).isEqualTo(0);
        assertThat(result.get(ids.get(HolderColors.COLORS + 1))).isEqualTo(1);
    }
}
