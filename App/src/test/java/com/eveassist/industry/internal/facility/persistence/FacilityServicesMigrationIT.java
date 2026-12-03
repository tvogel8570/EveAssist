package com.eveassist.industry.internal.facility.persistence;

import static org.assertj.core.api.Assertions.assertThat;

import com.eveassist.PostgresTestDatabase;
import java.sql.SQLException;
import java.util.ArrayList;
import org.flywaydb.core.Flyway;
import org.junit.jupiter.api.Test;

/**
 * The migration to structures from the SDE and services, run over facilities stored the old way: a structure the SDE
 * knows becomes its type, the others stay, and every facility keeps its manufacturing.
 */
class FacilityServicesMigrationIT {

    private static final String DATABASE = "facility_services";

    private static Flyway flyway(String url, String target) {
        var configured = Flyway.configure().dataSource(url, "eveassist_owner", "test-owner").locations("classpath:db/migration");
        return (target == null ? configured : configured.target(target)).load();
    }

    @Test
    void aKnownStructureBecomesItsTypeAndEveryFacilityKeepsItsManufacturing() throws SQLException {
        var url = PostgresTestDatabase.createEmptyDatabase(DATABASE);
        flyway(url, "20261203.0322").migrate();
        try (var connection = PostgresTestDatabase.superuser(DATABASE); var statement = connection.createStatement()) {
            statement.execute("INSERT INTO account (public_id, keycloak_sub, display_name) VALUES "
                    + "('00000000-0000-0000-0000-000000000001', 'services', 'Services')");
            statement.execute("""
                    INSERT INTO facility (public_id, owner_account_id, name, structure_type) VALUES
                        ('00000000-0000-0000-0000-00000000000a', '00000000-0000-0000-0000-000000000001', 'A Azbel', 'azbel'),
                        ('00000000-0000-0000-0000-00000000000b', '00000000-0000-0000-0000-000000000001', 'B Tatara', 'tatara'),
                        ('00000000-0000-0000-0000-00000000000c', '00000000-0000-0000-0000-000000000001', 'C Station', 'npc_station'),
                        ('00000000-0000-0000-0000-00000000000d', '00000000-0000-0000-0000-000000000001', 'D Citadel', 'upwell_no_bonus'),
                        ('00000000-0000-0000-0000-00000000000e', '00000000-0000-0000-0000-000000000001', 'E Not said', NULL)
                    """);

            flyway(url, null).migrate();

            var rows = new ArrayList<String>();
            try (var found = statement.executeQuery("""
                    SELECT f.name, f.structure_type, f.structure_type_id, s.service FROM facility f
                    JOIN facility_service s ON s.facility_id = f.id ORDER BY f.name
                    """)) {
                while (found.next()) {
                    rows.add(found.getString(1) + " " + found.getString(2) + " " + found.getObject(3) + " " + found.getString(4));
                }
            }
            assertThat(rows).containsExactly("A Azbel null 35826 manufacturing_plant", "B Tatara null 35836 manufacturing_plant",
                    "C Station npc_station null npc_factory", "D Citadel upwell_no_bonus null manufacturing_plant",
                    "E Not said null null manufacturing_plant");
        }
    }
}
