package com.eveassist.inventory.internal;

import com.eveassist.characters.Feature;
import com.eveassist.characters.LinkedCharacter;
import com.eveassist.characters.LinkedCharacters;
import com.eveassist.identity.Viewer;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.Map;
import java.util.UUID;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Component;

/**
 * The colour of each holder of an account's items, the same on every page and in every bar. A holder is given its
 * colour the first time it is seen and the colour is stored ({@code holder_color}), so it never changes afterwards:
 * not when a character is linked or unlinked, nor when a corporation appears or is renamed. A new holder gets the colour
 * the fewest of the account's holders have, the lowest number first, so a colour freed by a holder that is gone is
 * used again. Characters that are new together are given theirs in the order they were linked, and then corporations
 * by name. More than {@link #COLORS} holders share colours. The colours are classes in {@code app.css}
 * ({@code seg-0} and on), so no style is written into a page.
 */
@Component
class HolderColors {

    static final int COLORS = 24;

    private final LinkedCharacters linked;
    private final CorporationRepository corporations;
    private final JdbcClient jdbc;

    HolderColors(LinkedCharacters linked, CorporationRepository corporations, JdbcClient jdbc) {
        this.linked = linked;
        this.corporations = corporations;
        this.jdbc = jdbc;
    }

    /** The colour number of each character and corporation of the viewer's account, by the holder's id. */
    Map<UUID, Integer> of(Viewer viewer) {
        var account = viewer.accountId().value();
        var characters = linked.of(viewer).stream()
                .sorted(Comparator.comparing(LinkedCharacter::linkedAt).thenComparingLong(LinkedCharacter::eveCharacterId))
                .toList();
        var own = corporations.listFor(account);
        var holders = new ArrayList<UUID>();
        characters.forEach(c -> holders.add(c.id()));
        own.forEach(c -> holders.add(c.id()));

        var colors = new HashMap<UUID, Integer>();
        jdbc.sql("SELECT holder_id, color FROM holder_color WHERE owner_account_id = :account")
                .param("account", account)
                .query((rs, row) -> Map.entry(rs.getObject("holder_id", UUID.class), rs.getInt("color")))
                .list().forEach(e -> {
                    if (holders.contains(e.getKey())) {
                        colors.put(e.getKey(), e.getValue());
                    }
                });
        var uses = new int[COLORS];
        colors.values().forEach(color -> uses[color]++);
        for (var holder : holders) {
            if (!colors.containsKey(holder)) {
                var least = 0;
                for (var i = 1; i < COLORS; i++) {
                    if (uses[i] < uses[least]) {
                        least = i;
                    }
                }
                // a request at the same moment may have given this holder its colour: that one stands
                int color = jdbc.sql("""
                        INSERT INTO holder_color (holder_id, owner_account_id, color) VALUES (:holder, :account, :color)
                        ON CONFLICT (holder_id) DO UPDATE SET color = holder_color.color RETURNING color
                        """)
                        .param("holder", holder).param("account", account).param("color", least)
                        .query(Integer.class).single();
                uses[color]++;
                colors.put(holder, color);
            }
        }
        jdbc.sql("DELETE FROM holder_color WHERE owner_account_id = :account AND NOT (holder_id = ANY(:kept))")
                .param("account", account).param("kept", holders.toArray(UUID[]::new)).update();

        // a corporation is shown only when the account reads corporation assets
        if (characters.isEmpty() || !linked.featuresOn(viewer).contains(Feature.CORPORATION_ASSETS)) {
            own.forEach(c -> colors.remove(c.id()));
        }
        return colors;
    }
}
