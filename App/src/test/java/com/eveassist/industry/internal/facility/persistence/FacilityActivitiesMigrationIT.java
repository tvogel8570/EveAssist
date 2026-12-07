package com.eveassist.industry.internal.facility.persistence;

import static org.assertj.core.api.Assertions.assertThat;

import com.eveassist.PostgresTestDatabase;
import java.sql.SQLException;
import java.util.ArrayList;
import org.flywaydb.core.Flyway;
import org.junit.jupiter.api.Test;

/**
 * The migration to facilities by activity, run over facilities stored the old way: each one's index and tax move, so that
 * no cost changes. Every other test starts from an empty database, where it has nothing to move.
 */
class FacilityActivitiesMigrationIT {

    private static final String DATABASE = "facility_activities";

    private static Flyway flyway(String url, String target) {
        var configured = Flyway.configure().dataSource(url, "eveassist_owner", "test-owner").locations("classpath:db/migration");
        return (target == null ? configured : configured.target(target)).load();
    }

    @Test
    void eachFacilitysIndexBecomesItsOwnManufacturingIndexAndItsTaxTheManufacturingTax() throws SQLException {
        var url = PostgresTestDatabase.createEmptyDatabase(DATABASE);
        // everything up to the migration before the one under test
        flyway(url, "20261202.1718").migrate();
        try (var connection = PostgresTestDatabase.superuser(DATABASE); var statement = connection.createStatement()) {
            statement.execute("INSERT INTO account (public_id, keycloak_sub, display_name) VALUES "
                    + "('00000000-0000-0000-0000-000000000001', 'facilities', 'Facilities')");
            // as the developer's two: an index typed a while ago and no tax, and one with a tax
            statement.execute("""
                    INSERT INTO facility (public_id, owner_account_id, name, structure_type, structure_time_percent,
                        system_cost_index_percent, tax_percent, index_entered_at)
                    VALUES ('00000000-0000-0000-0000-00000000000a', '00000000-0000-0000-0000-000000000001', 'Dodenvale Azbel',
                            NULL, 20, 2.16, 0, '2026-11-25T10:00:00Z'),
                           ('00000000-0000-0000-0000-00000000000b', '00000000-0000-0000-0000-000000000001', 'Remy Martin',
                            'azbel', 20, 3.94, 0.25, '2026-11-25T11:00:00Z')
                    """);

            flyway(url, null).migrate();

            var indices = new ArrayList<String>();
            try (var found = statement.executeQuery("""
                    SELECT f.name, i.activity, i.index_percent, i.entered_at FROM facility_index i
                    JOIN facility f ON f.id = i.facility_id ORDER BY f.name
                    """)) {
                while (found.next()) {
                    indices.add(found.getString(1) + " " + found.getString(2) + " " + found.getBigDecimal(3).stripTrailingZeros()
                            + " " + found.getTimestamp(4).toInstant());
                }
            }
            assertThat(indices).containsExactly("Dodenvale Azbel manufacturing 2.16 2026-11-25T10:00:00Z",
                    "Remy Martin manufacturing 3.94 2026-11-25T11:00:00Z");
            var taxes = new ArrayList<String>();
            try (var found = statement.executeQuery("""
                    SELECT f.name, t.category, t.tax_percent FROM facility_tax t JOIN facility f ON f.id = t.facility_id
                    """)) {
                while (found.next()) {
                    taxes.add(found.getString(1) + " " + found.getString(2) + " " + found.getBigDecimal(3).stripTrailingZeros());
                }
            }
            // no tax is no row
            assertThat(taxes).containsExactly("Remy Martin manufacturing 0.25");
            try (var found = statement.executeQuery("""
                    SELECT count(*) FROM information_schema.columns WHERE table_name = 'facility'
                      AND column_name IN ('system_cost_index_percent', 'index_entered_at', 'tax_percent')
                    """)) {
                found.next();
                assertThat(found.getInt(1)).isZero();
            }
            try (var found = statement.executeQuery("SELECT count(*) FROM facility WHERE solar_system_id IS NOT NULL")) {
                found.next();
                assertThat(found.getInt(1)).isZero();
            }
        }
    }
}
