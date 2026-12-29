package com.eveassist.planetary.internal.persistence;

import com.eveassist.characters.Feature;
import com.eveassist.characters.FeatureDataOwner;
import com.eveassist.characters.LinkedCharacter;
import com.eveassist.characters.LinkedCharacters;
import com.eveassist.identity.AccountDataSource;
import com.eveassist.identity.AccountId;
import com.eveassist.identity.Viewer;
import java.time.OffsetDateTime;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.stream.Collectors;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;

/**
 * What an account may take with it, and what goes when it stops tracking colonies. The export holds the extractor
 * programs: the colonies and their buildings are what EVE shows now, and are read again.
 */
@Repository
class PlanetaryAccountData implements AccountDataSource, FeatureDataOwner {

    private final JdbcClient jdbc;
    private final LinkedCharacters characters;

    PlanetaryAccountData(JdbcClient jdbc, LinkedCharacters characters) {
        this.jdbc = jdbc;
        this.characters = characters;
    }

    @Override
    public Map<String, List<Map<String, Object>>> sections(AccountId account) {
        var names = characters.of(new Viewer(account)).stream()
                .collect(Collectors.toMap(LinkedCharacter::id, LinkedCharacter::name));
        record Program(UUID character, long planet, long pin, java.time.Instant started) {
        }
        var heads = new java.util.HashMap<Program, List<Map<String, Object>>>();
        jdbc.sql("""
                SELECT h.* FROM planetary_extractor_head h JOIN planetary_fetch f ON f.character_id = h.character_id
                WHERE f.account_id = :account ORDER BY h.head_id""")
                .param("account", account.value())
                .query(rs -> {
                    var program = new Program(rs.getObject("character_id", UUID.class), rs.getLong("planet_id"),
                            rs.getLong("pin_id"), rs.getObject("install_time", OffsetDateTime.class).toInstant());
                    var head = new LinkedHashMap<String, Object>();
                    head.put("headId", rs.getInt("head_id"));
                    head.put("latitude", rs.getDouble("latitude"));
                    head.put("longitude", rs.getDouble("longitude"));
                    heads.computeIfAbsent(program, key -> new java.util.ArrayList<>()).add(head);
                });
        var programs = jdbc.sql("""
                SELECT p.* FROM planetary_extractor_program p JOIN planetary_fetch f ON f.character_id = p.character_id
                WHERE f.account_id = :account ORDER BY p.character_id, p.planet_id, p.pin_id, p.install_time""")
                .param("account", account.value())
                .query((rs, n) -> {
                    var row = new LinkedHashMap<String, Object>();
                    row.put("character", names.get(rs.getObject("character_id", UUID.class)));
                    row.put("solarSystemId", rs.getInt("solar_system_id"));
                    row.put("planetId", rs.getLong("planet_id"));
                    row.put("planetType", rs.getString("planet_type"));
                    row.put("extractorId", rs.getLong("pin_id"));
                    row.put("extractorTypeId", rs.getInt("extractor_type"));
                    row.put("productTypeId", rs.getInt("product_type_id"));
                    row.put("startedAt", text(rs.getObject("install_time", OffsetDateTime.class)));
                    row.put("expiresAt", text(rs.getObject("expiry_time", OffsetDateTime.class)));
                    row.put("cycleSeconds", rs.getInt("cycle_time"));
                    row.put("quantityPerCycle", rs.getInt("qty_per_cycle"));
                    row.put("heads", rs.getInt("head_count"));
                    var radius = rs.getObject("head_radius", Double.class);
                    if (radius != null) {
                        row.put("headRadius", radius);
                    }
                    var positions = heads.get(new Program(rs.getObject("character_id", UUID.class),
                            rs.getLong("planet_id"), rs.getLong("pin_id"),
                            rs.getObject("install_time", OffsetDateTime.class).toInstant()));
                    if (positions != null) {
                        row.put("headPositions", positions);
                    }
                    row.put("firstSeenAt", text(rs.getObject("first_seen_at", OffsetDateTime.class)));
                    return (Map<String, Object>) row;
                }).list();
        return Map.of("extractorPrograms", programs);
    }

    @Override
    public void turnedOff(AccountId account, Feature feature) {
        if (feature == Feature.PLANETARY) {
            jdbc.sql("DELETE FROM planetary_fetch WHERE account_id = :account")
                    .param("account", account.value()).update();
        }
    }

    private static String text(OffsetDateTime time) {
        return time.toInstant().toString();
    }
}
