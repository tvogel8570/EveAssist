package com.eveassist.industry.internal.facility.persistence;

import static org.assertj.core.api.Assertions.assertThat;

import com.eveassist.PostgresTestDatabase;
import java.sql.SQLException;
import java.util.ArrayList;
import org.flywaydb.core.Flyway;
import org.junit.jupiter.api.Test;

/**
 * The migration to structure bonuses from the SDE, run over facilities stored the old way: one typed as the old form
 * proposed for its structure needs nothing kept; one typed otherwise keeps its typed bonuses, so that no cost changes.
 */
class FacilityStructureBonusesMigrationIT {

    private static final String DATABASE = "facility_structure_bonuses";

    private static Flyway flyway(String url, String target) {
        var configured = Flyway.configure().dataSource(url, "eveassist_owner", "test-owner").locations("classpath:db/migration");
        return (target == null ? configured : configured.target(target)).load();
    }

    @Test
    void aFacilityTypedOtherwiseThanItsStructureKeepsItsTypedBonuses() throws SQLException {
        var url = PostgresTestDatabase.createEmptyDatabase(DATABASE);
        flyway(url, "20261203.0453").migrate();
        try (var connection = PostgresTestDatabase.superuser(DATABASE); var statement = connection.createStatement()) {
            statement.execute("INSERT INTO account (public_id, keycloak_sub, display_name) VALUES "
                    + "('00000000-0000-0000-0000-000000000001', 'bonuses', 'Bonuses')");
            statement.execute("""
                    INSERT INTO facility (public_id, owner_account_id, name, structure_type, structure_type_id,
                        structure_material_percent, structure_time_percent, structure_cost_percent) VALUES
                        ('00000000-0000-0000-0000-00000000000a', '00000000-0000-0000-0000-000000000001', 'A Azbel as proposed', NULL, 35826, 1, 20, 4),
                        ('00000000-0000-0000-0000-00000000000b', '00000000-0000-0000-0000-000000000001', 'B Azbel typed over', NULL, 35826, 1, 20, 3),
                        ('00000000-0000-0000-0000-00000000000c', '00000000-0000-0000-0000-000000000001', 'C Tatara', NULL, 35836, 0, 0, 0),
                        ('00000000-0000-0000-0000-00000000000d', '00000000-0000-0000-0000-000000000001', 'D Fortizar typed', 'upwell_no_bonus', NULL, 0, 15, 3),
                        ('00000000-0000-0000-0000-00000000000e', '00000000-0000-0000-0000-000000000001', 'E Not said', NULL, NULL, 1, 20, 4)
                    """);

            flyway(url, null).migrate();

            var rows = new ArrayList<String>();
            try (var found = statement.executeQuery("SELECT name, structure_bonuses_typed FROM facility ORDER BY name")) {
                while (found.next()) {
                    rows.add(found.getString(1) + " " + found.getBoolean(2));
                }
            }
            // only an SDE structure is marked: the others use their typed bonuses whatever the mark
            assertThat(rows).containsExactly("A Azbel as proposed false", "B Azbel typed over true", "C Tatara false",
                    "D Fortizar typed false", "E Not said false");
        }
    }
}
