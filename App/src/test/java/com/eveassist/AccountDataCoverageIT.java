package com.eveassist;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.TreeSet;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.jdbc.core.simple.JdbcClient;

/**
 * A new table that belongs to an account goes with it when the account is deleted, because the database cascades, but nothing
 * puts it in "Download my data". So every such table is named here, with the export section it is in or why it is in none.
 * A table no list names fails this test.
 */
class AccountDataCoverageIT extends IntegrationTest {

    /** Table to the section of the export that holds it. */
    private static final Map<String, String> EXPORTED = new LinkedHashMap<>();
    /** Table to why it is not in the export. */
    private static final Map<String, String> LEFT_OUT = new HashMap<>();

    static {
        EXPORTED.put("account", "account");
        EXPORTED.put("account_feature", "features");
        EXPORTED.put("planetary_extractor_program", "extractorPrograms");
        EXPORTED.put("planetary_extractor_head", "extractorPrograms");
        EXPORTED.put("watch_consent", "attackWatch");
        EXPORTED.put("watch_rule", "attackWatch");
        EXPORTED.put("watch_destination", "attackDestinations");
        EXPORTED.put("watch_destination_setting", "attackDestinations");
        EXPORTED.put("character", "characters");
        EXPORTED.put("character_order", "marketOrders");
        EXPORTED.put("character_order_price", "marketOrderPrices");
        EXPORTED.put("character_wallet_transaction", "walletTransactions");
        EXPORTED.put("character_wallet_journal", "walletJournal");
        EXPORTED.put("character_market_gap", "marketGaps");
        EXPORTED.put("trading_consent", "marketCollection");
        EXPORTED.put("plan", "plans");
        EXPORTED.put("plan_product", "plans");
        EXPORTED.put("plan_bought_part", "plans");
        EXPORTED.put("project_default", "projectDefaults");
        EXPORTED.put("project_default_skill", "projectDefaults");
        EXPORTED.put("facility", "facilities");
        EXPORTED.put("facility_index", "facilities");
        EXPORTED.put("facility_rig", "facilities");
        EXPORTED.put("facility_tax", "facilities");
        EXPORTED.put("facility_service", "facilities");
        EXPORTED.put("system_index", "systemCostIndices");
        EXPORTED.put("project", "projects");
        EXPORTED.put("project_product", "projects");
        EXPORTED.put("project_bought_part", "projects");
        EXPORTED.put("project_item", "projects");
        EXPORTED.put("project_container", "projects");
        EXPORTED.put("project_job", "industryJobs");
        EXPORTED.put("industry_job_fetch", "industryJobReads");
        EXPORTED.put("project_skill", "projects");
        EXPORTED.put("project_price", "projects");
        EXPORTED.put("project_quote", "quotes");
        EXPORTED.put("analysis", "analyses");
        EXPORTED.put("analysis_branch", "analyses");
        EXPORTED.put("analysis_skill", "analyses");
        EXPORTED.put("analysis_mark", "analyses");

        LEFT_OUT.put("character_token", "a token is never in the export");
        for (var table : new String[] {"planetary_fetch", "planetary_colony", "planetary_pin",
                "planetary_pin_content"}) {
            LEFT_OUT.put(table, "what EVE shows now, read again while tracking is on; the programs are exported");
        }
        LEFT_OUT.put("watch_character_state", "when the next poll is due");
        LEFT_OUT.put("trading_poll_state", "when the next poll is due");
        LEFT_OUT.put("watch_delivery", "EVE notifications waiting to be sent, and which were sent");
        for (var table : new String[] {"character_asset", "character_blueprint", "character_structure", "character_corporation",
                "character_fetch", "corporation", "corporation_asset", "corporation_blueprint", "corporation_division",
                "corporation_fetch"}) {
            LEFT_OUT.put(table, "EVE data, fetched again when a character is linked (decided 2026-11-11)");
        }
        LEFT_OUT.put("plan_price", "the prices a plan was costed with (decided with the plans export)");
        LEFT_OUT.put("project_costing", "worked out from the project; a quote's delivered cost is in the quotes (2026-11-29)");
        LEFT_OUT.put("project_trace", "left out as the developer decided (requirements/projects.md, Costing trace)");
        LEFT_OUT.put("holder_color", "a display colour, given again when a character or corporation is next shown");
        LEFT_OUT.put("analysis_result", "worked out again by running the analysis");
    }

    @Autowired
    JdbcClient jdbc;

    @Test
    void everyTableThatBelongsToAnAccountIsExportedOrSaysWhyNot() {
        var tables = new TreeSet<>(jdbc.sql("""
                WITH RECURSIVE owned AS (
                    SELECT 'public.account'::regclass AS t
                    UNION
                    SELECT c.conrelid::regclass FROM pg_constraint c JOIN owned o ON c.confrelid = o.t WHERE c.contype = 'f')
                SELECT r.relname FROM owned o JOIN pg_class r ON r.oid = o.t
                """).query(String.class).list());
        var named = new TreeSet<>(EXPORTED.keySet());
        named.addAll(LEFT_OUT.keySet());

        assertThat(named).as("add a new table to the export, or to LEFT_OUT with the reason").isEqualTo(tables);
        assertThat(EXPORTED.keySet()).doesNotContainAnyElementsOf(LEFT_OUT.keySet());
    }

    @Autowired
    com.eveassist.identity.internal.AccountData data;

    @Test
    void everySectionNamedAboveIsInTheExport() {
        var sub = newSub();
        viewerFor(sub);

        var export = data.export(accounts.findByKeycloakSub(sub).orElseThrow());

        // a section with nothing in it is written as an empty list, so that its name is there for a new account too
        assertThat(export.keySet()).containsAll(EXPORTED.values());
    }
}
