package com.eveassist.planetary.internal.background;

import com.eveassist.esi.CharacterColony;
import com.eveassist.esi.ColonyPin;
import com.eveassist.identity.AccountId;
import java.time.Instant;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.util.List;
import java.util.UUID;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;
import org.springframework.transaction.annotation.Transactional;

/** Writes the colonies, with no viewer: only the background read may use it (checked by the architecture tests). */
@Repository
class ColonyBackgroundRepository {

    private final JdbcClient jdbc;

    ColonyBackgroundRepository(JdbcClient jdbc) {
        this.jdbc = jdbc;
    }

    /** Claims a character that is due, so that a read that dies is not tried again at once. False when not due. */
    boolean begin(UUID characterId, AccountId account, Instant now, Instant retry) {
        return jdbc.sql("""
                INSERT INTO planetary_fetch (character_id, account_id, next_read_at)
                VALUES (:character, :account, :retry)
                ON CONFLICT (character_id) DO UPDATE SET next_read_at = :retry
                WHERE planetary_fetch.next_read_at <= :now""")
                .param("character", characterId).param("account", account.value())
                .param("retry", at(retry)).param("now", at(now))
                .update() > 0;
    }

    void finish(UUID characterId, Instant next, String problem) {
        jdbc.sql("UPDATE planetary_fetch SET next_read_at = :next, problem = :problem WHERE character_id = :character")
                .param("next", at(next)).param("problem", problem).param("character", characterId).update();
    }

    /** A read that got everything, whether or not anything had changed. */
    void markRead(UUID characterId, Instant now) {
        jdbc.sql("UPDATE planetary_fetch SET list_read_at = :now WHERE character_id = :character")
                .param("now", at(now)).param("character", characterId).update();
    }

    boolean listRead(UUID characterId) {
        return jdbc.sql("""
                SELECT count(*) FROM planetary_fetch
                WHERE character_id = :character AND list_read_at IS NOT NULL""")
                .param("character", characterId).query(Long.class).single() > 0;
    }

    List<Long> planets(UUID characterId) {
        return jdbc.sql("SELECT planet_id FROM planetary_colony WHERE character_id = :character ORDER BY planet_id")
                .param("character", characterId).query(Long.class).list();
    }

    /** Replaces the character's colonies with these. Their programs are kept. */
    @Transactional
    void saveColonies(UUID characterId, List<CharacterColony> colonies, Instant now) {
        var kept = colonies.stream().map(CharacterColony::planetId).toList();
        if (kept.isEmpty()) {
            jdbc.sql("DELETE FROM planetary_colony WHERE character_id = :character")
                    .param("character", characterId).update();
        } else {
            jdbc.sql("DELETE FROM planetary_colony WHERE character_id = :character AND planet_id NOT IN (:kept)")
                    .param("character", characterId).param("kept", kept).update();
        }
        for (var colony : colonies) {
            jdbc.sql("""
                    INSERT INTO planetary_colony (character_id, planet_id, solar_system_id, planet_type, upgrade_level,
                        num_pins, last_update)
                    VALUES (:character, :planet, :system, :type, :level, :pins, :updated)
                    ON CONFLICT (character_id, planet_id) DO UPDATE SET solar_system_id = :system, planet_type = :type,
                        upgrade_level = :level, num_pins = :pins, last_update = :updated""")
                    .param("character", characterId).param("planet", colony.planetId())
                    .param("system", colony.solarSystemId()).param("type", colony.planetType())
                    .param("level", colony.upgradeLevel()).param("pins", colony.numPins())
                    .param("updated", at(colony.lastUpdate())).update();
        }
        jdbc.sql("UPDATE planetary_fetch SET list_read_at = :now WHERE character_id = :character")
                .param("now", at(now)).param("character", characterId).update();
    }

    /** Replaces a colony's buildings and keeps the program of each extractor that has one. */
    @Transactional
    void saveLayout(UUID characterId, long planetId, List<ColonyPin> pins, Instant now) {
        jdbc.sql("DELETE FROM planetary_pin WHERE character_id = :character AND planet_id = :planet")
                .param("character", characterId).param("planet", planetId).update();
        for (var pin : pins) {
            var extractor = pin.extractor();
            jdbc.sql("""
                    INSERT INTO planetary_pin (character_id, planet_id, pin_id, type_id, schematic_id, product_type_id,
                        cycle_time, qty_per_cycle, head_count, install_time, expiry_time, last_cycle_start)
                    VALUES (:character, :planet, :pin, :type, :schematic, :product, :cycle, :quantity, :heads,
                        :installed, :expires, :lastCycle)""")
                    .param("character", characterId).param("planet", planetId).param("pin", pin.pinId())
                    .param("type", pin.typeId()).param("schematic", pin.schematicId())
                    .param("product", extractor == null ? null : extractor.productTypeId())
                    .param("cycle", extractor == null ? null : extractor.cycleTime())
                    .param("quantity", extractor == null ? null : extractor.qtyPerCycle())
                    .param("heads", extractor == null ? null : extractor.heads().size())
                    .param("installed", at(pin.installTime())).param("expires", at(pin.expiryTime()))
                    .param("lastCycle", at(pin.lastCycleStart())).update();
            for (var content : pin.contents()) {
                jdbc.sql("""
                        INSERT INTO planetary_pin_content (character_id, planet_id, pin_id, type_id, amount)
                        VALUES (:character, :planet, :pin, :type, :amount)""")
                        .param("character", characterId).param("planet", planetId).param("pin", pin.pinId())
                        .param("type", content.typeId()).param("amount", content.amount()).update();
            }
            if (extractor != null && pin.installTime() != null && pin.expiryTime() != null
                    && extractor.productTypeId() != null && extractor.cycleTime() != null
                    && extractor.qtyPerCycle() != null) {
                keep(characterId, planetId, pin, now);
            }
        }
    }

    // a program is one start of one extractor: read again, it is brought up to date; a later start is another row
    private void keep(UUID characterId, long planetId, ColonyPin pin, Instant now) {
        var extractor = pin.extractor();
        jdbc.sql("""
                INSERT INTO planetary_extractor_program (character_id, planet_id, pin_id, install_time, expiry_time,
                    solar_system_id, planet_type, extractor_type, product_type_id, cycle_time, qty_per_cycle,
                    head_count, head_radius, first_seen_at)
                SELECT character_id, planet_id, :pin, :installed, :expires, solar_system_id, planet_type, :type,
                    :product, :cycle, :quantity, :heads, :radius, :now
                FROM planetary_colony WHERE character_id = :character AND planet_id = :planet
                ON CONFLICT (character_id, planet_id, pin_id, install_time) DO UPDATE SET expiry_time = :expires,
                    product_type_id = :product, cycle_time = :cycle, qty_per_cycle = :quantity, head_count = :heads,
                    head_radius = :radius""")
                .param("character", characterId).param("planet", planetId).param("pin", pin.pinId())
                .param("installed", at(pin.installTime())).param("expires", at(pin.expiryTime()))
                .param("type", pin.typeId()).param("product", extractor.productTypeId())
                .param("cycle", extractor.cycleTime()).param("quantity", extractor.qtyPerCycle())
                .param("heads", extractor.heads().size()).param("radius", extractor.headRadius()).param("now", at(now))
                .update();
        keepHeads(characterId, planetId, pin);
    }

    // the program's heads as last read
    private void keepHeads(UUID characterId, long planetId, ColonyPin pin) {
        jdbc.sql("""
                DELETE FROM planetary_extractor_head WHERE character_id = :character AND planet_id = :planet
                    AND pin_id = :pin AND install_time = :installed""")
                .param("character", characterId).param("planet", planetId).param("pin", pin.pinId())
                .param("installed", at(pin.installTime())).update();
        for (var head : pin.extractor().heads()) {
            // none when the program was not kept, which is when its colony is not in the list
            jdbc.sql("""
                    INSERT INTO planetary_extractor_head (character_id, planet_id, pin_id, install_time, head_id,
                        latitude, longitude)
                    SELECT character_id, planet_id, pin_id, install_time, :head, :latitude, :longitude
                    FROM planetary_extractor_program WHERE character_id = :character AND planet_id = :planet
                        AND pin_id = :pin AND install_time = :installed""")
                    .param("head", head.headId()).param("latitude", head.latitude())
                    .param("longitude", head.longitude()).param("character", characterId).param("planet", planetId)
                    .param("pin", pin.pinId()).param("installed", at(pin.installTime())).update();
        }
    }

    /** Deletes everything stored for any character that is not one of these. */
    void deleteAllBut(List<UUID> tracked) {
        if (tracked.isEmpty()) {
            jdbc.sql("DELETE FROM planetary_fetch").update();
        } else {
            jdbc.sql("DELETE FROM planetary_fetch WHERE character_id NOT IN (:tracked)")
                    .param("tracked", tracked).update();
        }
    }

    private static OffsetDateTime at(Instant instant) {
        return instant == null ? null : instant.atOffset(ZoneOffset.UTC);
    }
}
