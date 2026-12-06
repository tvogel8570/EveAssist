package com.eveassist.industry.internal.project.costing.persistence;

import static org.assertj.core.api.Assertions.assertThat;

import com.eveassist.PostgresTestDatabase;
import java.sql.SQLException;
import java.sql.Statement;
import org.flywaydb.core.Flyway;
import org.junit.jupiter.api.Test;

/**
 * The migration that takes the invention estimate warning out of stored analysis results and project costings, run over rows shaped as the
 * development data held them on 2026-12-06: 726 results naming it, and two Draft costings whose only warnings it was, not quotable for that
 * alone. Every other test starts from an empty database, where it has nothing to change.
 */
class InventionNoLongerEstimatedMigrationIT {

    private static final String DATABASE = "invention_no_longer_estimated";
    private static final String OWNER = "00000000-0000-0000-0000-000000000001";

    private static Flyway flyway(String url, String target) {
        var configured = Flyway.configure().dataSource(url, "eveassist_owner", "test-owner").locations("classpath:db/migration");
        return (target == null ? configured : configured.target(target)).load();
    }

    @Test
    void theWarningIsTakenOutAndACostingItAloneKeptFromBeingQuotedBecomesQuotable() throws SQLException {
        var url = PostgresTestDatabase.createEmptyDatabase(DATABASE);
        // everything up to the migration before the one under test
        flyway(url, "20261205.1424").migrate();
        try (var connection = PostgresTestDatabase.superuser(DATABASE); var statement = connection.createStatement()) {
            statement.execute("INSERT INTO account (public_id, keycloak_sub, display_name) VALUES ('" + OWNER + "', 'estimate', 'Estimate')");
            var analysis = id(statement, "INSERT INTO analysis (public_id, owner_account_id, name, industry_level, advanced_industry_level,"
                    + " implant_time_percent, isk_per_cubic_meter, material_price_side, parts_mode, selling_basis, broker_fee_percent,"
                    + " sales_tax_percent, flat_fee) VALUES ('00000000-0000-0000-0000-0000000000a1', '" + OWNER
                    + "', 'A', 5, 5, 3, 0, 'sell', 'cheapest', 'sell_order', 1.5, 3.375, 0) RETURNING id");
            result(statement, analysis, 11969, "[{\"kind\": \"INVENTION_ESTIMATED\", \"name\": \"Arazu\", \"typeId\": 11969}]");
            result(statement, analysis, 12003, "[{\"kind\": \"INVENTION_ESTIMATED\", \"name\": \"Zealot\", \"typeId\": 12003},"
                    + " {\"kind\": \"NO_RESEARCH_FACILITY\", \"name\": \"Zealot\", \"typeId\": 12003}]");
            result(statement, analysis, 622, "[{\"kind\": \"UNPRICED_MATERIAL\", \"name\": \"Stabber\", \"typeId\": 622}]");
            // the Arazu's costing: the estimate its only warning, with a quote price
            var arazu = costing(statement, "b1", "[{\"kind\": \"invention_estimated\", \"type\": 11969}]", true);
            // a notice beside it does not block a quote
            var notice = costing(statement, "b2",
                    "[{\"kind\": \"invention_estimated\", \"type\": 11969}, {\"kind\": \"contract_blueprint\", \"type\": 11963}]", true);
            // a warning that blocks a quote still does
            var blocked = costing(statement, "b3",
                    "[{\"kind\": \"invention_estimated\", \"type\": 11969}, {\"kind\": \"no_research_facility\", \"type\": 11969}]", true);
            // with no quote price there is no quote to issue
            var unpriced = costing(statement, "b4", "[{\"kind\": \"invention_estimated\", \"type\": 11969}]", false);
            // a costing without the estimate is left as it was, even one stored not quotable
            var untouched = costing(statement, "b5", "[]", true);

            flyway(url, null).migrate();

            assertThat(text(statement, "SELECT string_agg(warnings::text, ' | ' ORDER BY type_id) FROM analysis_result"))
                    .isEqualTo("[{\"kind\": \"UNPRICED_MATERIAL\", \"name\": \"Stabber\", \"typeId\": 622}] | []"
                            + " | [{\"kind\": \"NO_RESEARCH_FACILITY\", \"name\": \"Zealot\", \"typeId\": 12003}]");
            assertThat(costingAfter(statement, arazu)).isEqualTo("true true []");
            assertThat(costingAfter(statement, notice)).isEqualTo("true true [{\"kind\": \"contract_blueprint\", \"type\": 11963}]");
            assertThat(costingAfter(statement, blocked))
                    .isEqualTo("false false [{\"kind\": \"no_research_facility\", \"type\": 11969}]");
            assertThat(costingAfter(statement, unpriced)).isEqualTo("false false []");
            assertThat(costingAfter(statement, untouched)).isEqualTo("false false []");
        }
    }

    private static long id(Statement statement, String sql) throws SQLException {
        try (var made = statement.executeQuery(sql)) {
            made.next();
            return made.getLong(1);
        }
    }

    private static String text(Statement statement, String sql) throws SQLException {
        try (var found = statement.executeQuery(sql)) {
            found.next();
            return found.getString(1);
        }
    }

    private static void result(Statement statement, long analysis, int type, String warnings) throws SQLException {
        statement.execute("INSERT INTO analysis_result (analysis_id, type_id, name, runs, units, build_seconds, warnings,"
                + " document_format_version, breakdown) VALUES (" + analysis + ", " + type + ", 'Item', 1, 1, 1, '" + warnings
                + "', 1, '{}')");
    }

    /** A Draft costing stored not quotable, as the estimate made every costing of an invented item. */
    private static long costing(Statement statement, String suffix, String warnings, boolean quoted) throws SQLException {
        var project = id(statement, "INSERT INTO project (public_id, owner_account_id, name) VALUES ('00000000-0000-0000-0000-0000000000"
                + suffix + "', '" + OWNER + "', 'P') RETURNING id");
        var quote = quoted ? "{\"mode\": \"margin\", \"price\": 1560685000.00}" : "null";
        return id(statement, "INSERT INTO project_costing (project_id, costed_project_version, costed_sde_version, delivered_cost, quotable,"
                + " document_format_version, document) VALUES (" + project + ", 1, 'sde', 1, false, 1, '{\"quotable\": false, \"quote\": "
                + quote + ", \"warnings\": " + warnings + "}') RETURNING id");
    }

    /** The column, the document's flag and its warnings. */
    private static String costingAfter(Statement statement, long costing) throws SQLException {
        return text(statement, "SELECT quotable || ' ' || (document ->> 'quotable') || ' ' || (document -> 'warnings')::text FROM project_costing"
                + " WHERE id = " + costing);
    }
}
