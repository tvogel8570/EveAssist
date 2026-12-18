package com.eveassist.sde.internal;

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

    public Optional<String> name(long itemId) {
        return jdbc.sql("SELECT \"itemName\" FROM sde.\"mapDenormalize\" WHERE \"itemID\" = ?")
                .param(itemId).query(String.class).optional();
    }
}
