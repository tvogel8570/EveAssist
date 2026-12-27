package com.eveassist.sde.internal;

import com.eveassist.sde.Planet;
import com.eveassist.sde.TypeId;
import java.util.List;
import java.util.Optional;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Component;

/** The names of planets, moons and other places in space. There are too many to hold in memory, so each is looked up. */
@Component
public class CelestialData {

    private final JdbcClient jdbc;

    CelestialData(JdbcClient jdbc) {
        this.jdbc = jdbc;
    }

    /** The planets of a solar system, from the sun outwards. */
    public List<Planet> planetsOf(long solarSystemId) {
        return jdbc.sql("""
                SELECT "itemName", "typeID" FROM sde."mapDenormalize"
                WHERE "solarSystemID" = ? AND "groupID" = 7 ORDER BY "itemID"
                """)
                .param(solarSystemId)
                .query((rs, row) -> new Planet(rs.getString("itemName"), new TypeId(rs.getInt("typeID"))))
                .list();
    }

    public Optional<String> name(long itemId) {
        return jdbc.sql("SELECT \"itemName\" FROM sde.\"mapDenormalize\" WHERE \"itemID\" = ?")
                .param(itemId).query(String.class).optional();
    }
}
