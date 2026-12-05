package com.eveassist.industry.internal.project.quote.application;

import static org.assertj.core.api.Assertions.assertThat;

import com.eveassist.IntegrationTest;
import com.eveassist.identity.Viewer;
import com.eveassist.identity.internal.AccountData;
import com.eveassist.industry.FacilityId;
import com.eveassist.industry.ProjectId;
import com.eveassist.industry.internal.project.application.ProjectEditing;
import com.eveassist.industry.internal.project.application.ProjectEntry;
import com.eveassist.industry.internal.project.application.ProjectRepository;
import com.eveassist.industry.internal.project.application.TwoHaulers;
import com.eveassist.market.AdjustedPriceService;
import java.math.BigDecimal;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.jdbc.core.simple.JdbcClient;
import tools.jackson.databind.json.JsonMapper;

/** What "Download my data" holds of facilities, projects and quotes, with the scenario of {@link TwoHaulers}. */
class ProjectAccountDataIT extends IntegrationTest {

    private static final Instant EXPIRES = Instant.parse("2030-01-02T03:04:05Z");

    @Autowired
    AccountData data;

    @Autowired
    ProjectQuoting quoting;

    @Autowired
    QuoteExport shared;

    @Autowired
    ProjectEntry entry;

    @Autowired
    ProjectEditing editing;

    @Autowired
    ProjectRepository projects;

    @Autowired
    AdjustedPriceService adjusted;

    @Autowired
    JdbcClient jdbc;

    private TwoHaulers haulers;

    @BeforeEach
    void adjustedPricesAndScenario() {
        haulers = new TwoHaulers(editing, projects, jdbc);
        esi.adjustedPrice(TRITANIUM.value(), "4");
        esi.adjustedPrice(PILOTS_MINERAL.value(), "8");
        esi.adjustedPrice(COMPONENT.value(), "100");
        adjusted.refresh();
    }

    @SuppressWarnings("unchecked")
    private List<Map<String, Object>> section(String sub, String name) {
        return (List<Map<String, Object>>) data.export(accounts.findByKeycloakSub(sub).orElseThrow()).get(name);
    }

    @SuppressWarnings("unchecked")
    private static List<Map<String, Object>> list(Map<String, Object> row, String name) {
        return (List<Map<String, Object>>) row.get(name);
    }

    private static BigDecimal number(Object value) {
        return new BigDecimal(value.toString());
    }

    private ProjectId quoted(Viewer owner, FacilityId facility, String name) {
        var id = haulers.project(owner, facility, name, null);
        entry.cost(owner, id);
        var version = projects.find(owner, id).orElseThrow().version();
        quoting.issue(owner, new IssueQuoteCommand(id, version, "Buyer " + name, "deliver by contract", EXPIRES));
        return id;
    }

    @Test
    void aFacilityIsExportedWithEveryValueTyped() {
        var sub = newSub();
        var facility = haulers.azbel(viewerFor(sub), "2.5");

        var row = section(sub, "facilities").getFirst();

        assertThat(row).containsEntry("id", facility.value().toString()).containsEntry("name", "Azbel")
                .containsEntry("structureType", null);
        assertThat(number(row.get("structureMaterialPercent"))).isEqualByComparingTo("1");
        assertThat(number(row.get("rigMaterialPercent"))).isEqualByComparingTo("0");
        assertThat(number(row.get("structureTimePercent"))).isEqualByComparingTo("20");
        assertThat(number(row.get("rigTimePercent"))).isEqualByComparingTo("0");
        assertThat(number(row.get("structureCostPercent"))).isEqualByComparingTo("4");
        assertThat(number(row.get("sccSurchargePercent"))).isEqualByComparingTo("4");
        assertThat(row).containsEntry("solarSystemId", null).containsEntry("securityBand", null)
                .containsEntry("rigTypeIds", java.util.List.of()).containsEntry("taxes", java.util.List.of());
        // a facility with no system has its own indices, each with when it was typed
        assertThat((java.util.List<?>) row.get("costIndices")).singleElement().satisfies(index -> {
            var line = (java.util.Map<?, ?>) index;
            assertThat(line.get("activity")).isEqualTo("manufacturing");
            assertThat(number(line.get("percent"))).isEqualByComparingTo("2.5");
            assertThat(line.get("enteredAt")).isNotNull();
        });
        assertThat(row).containsKeys("createdAt", "updatedAt");
    }

    @Test
    void aProjectIsExportedWithItsSettingsProductsItemsSkillsAndPrices() {
        var sub = newSub();
        var owner = viewerFor(sub);
        var facility = haulers.azbel(owner, "2");
        var id = haulers.project(owner, facility, "Draft hulls", null);
        jdbc.sql("""
                INSERT INTO project_bought_part (project_id, type_id) SELECT id, :type FROM project WHERE public_id = :id
                """).param("type", COMPONENT.value()).param("id", id.value()).update();
        jdbc.sql("""
                UPDATE project SET buyer_name = 'A buyer', note = 'a note', archived_at = '2026-11-20T10:00:00Z'
                WHERE public_id = :id""").param("id", id.value()).update();

        var project = section(sub, "projects").getFirst();

        assertThat(project).containsEntry("id", id.value().toString()).containsEntry("name", "Draft hulls")
                .containsEntry("status", "draft").containsEntry("buyerName", "A buyer").containsEntry("note", "a note")
                .containsEntry("archivedAt", "2026-11-20T10:00:00Z").containsEntry("priceBasis", "sell")
                .containsEntry("quoteMode", "margin").containsEntry("industry", 5).containsEntry("advancedIndustry", 5)
                .containsEntry("defaultFacility", "Azbel").containsEntry("defaultFacilityId", facility.value().toString())
                .containsEntry("startedFromPlan", null);
        assertThat(number(project.get("marginPercent"))).isEqualByComparingTo("20");
        assertThat(project).containsKeys("createdAt", "iskPerHour", "iskPerCubicMeter", "contractFee", "premiumPercent",
                "quoteStep", "splitStrategy", "maxJobSeconds", "implantTimePercent");
        assertThat(list(project, "products")).singleElement().satisfies(row -> assertThat(row)
                .containsEntry("typeId", HAULER.value()).containsEntry("name", "Test Hauler").containsEntry("quantity", 2L));
        assertThat(list(project, "boughtParts")).singleElement().satisfies(row -> assertThat(row)
                .containsEntry("typeId", COMPONENT.value()).containsEntry("name", "Test Component"));
        assertThat(list(project, "items")).singleElement().satisfies(row -> assertThat(row)
                .containsEntry("typeId", HAULER.value()).containsEntry("blueprint", "typed").containsEntry("me", 10)
                .containsEntry("te", 20).containsEntry("facility", null).containsKeys("blueprintCostPerRun", "splitStrategy",
                        "maxJobSeconds", "facilityId"));
        assertThat(list(project, "skills")).extracting(row -> row.get("level")).containsExactlyInAnyOrder(5, 3);
        var tritanium = list(project, "prices").stream().filter(row -> row.get("typeId").equals(TRITANIUM.value())).findFirst()
                .orElseThrow();
        assertThat(tritanium).containsEntry("source", "market").containsEntry("asOf", "2026-11-18T12:00:00Z");
        assertThat(number(tritanium.get("sell"))).isEqualByComparingTo("5");
        assertThat(number(tritanium.get("buy"))).isEqualByComparingTo("4");
        assertThat(project).containsEntry("researchFacility", null).containsEntry("inventsByDefault", false);
    }

    @Test
    void aProjectsResearchFacilityAndAnInventedItemsDecryptorAreExported() {
        var sub = newSub();
        var owner = viewerFor(sub);
        var facility = haulers.azbel(owner, "2");
        var id = haulers.project(owner, facility, "Invented hulls", null);
        jdbc.sql("""
                UPDATE project SET research_facility_id = (SELECT id FROM facility WHERE public_id = :facility),
                    invents_by_default = true
                WHERE public_id = :id""").param("facility", facility.value()).param("id", id.value()).update();
        jdbc.sql("""
                UPDATE project_item SET blueprint_kind = 'invented', decryptor_choice = 'chosen', decryptor_type_id = 34201
                WHERE project_id = (SELECT id FROM project WHERE public_id = :id)""").param("id", id.value()).update();

        var project = section(sub, "projects").getFirst();

        assertThat(project).containsEntry("researchFacility", "Azbel")
                .containsEntry("researchFacilityId", facility.value().toString()).containsEntry("inventsByDefault", true);
        assertThat(list(project, "items")).singleElement().satisfies(row -> assertThat(row)
                .containsEntry("blueprint", "invented").containsEntry("decryptor", "chosen")
                .containsEntry("decryptorTypeId", 34201).containsKey("decryptorName"));
    }

    @Test
    void aQuoteIsExportedWithWhatTheBuyerWasSentAndTheInputsItWasIssuedWith() {
        var sub = newSub();
        var owner = viewerFor(sub);
        var facility = haulers.azbel(owner, "2");
        var id = quoted(owner, facility, "Quoted hulls");

        var quote = section(sub, "quotes").getFirst();

        assertThat(quote).containsEntry("project", "Quoted hulls").containsEntry("projectId", id.value().toString())
                .containsEntry("number", 1).containsEntry("buyerName", "Buyer Quoted hulls")
                .containsEntry("note", "deliver by contract").containsEntry("expiresAt", EXPIRES.toString())
                .containsEntry("mode", "margin").containsKey("issuedAt");
        assertThat(number(quote.get("price"))).isEqualByComparingTo("15000");
        assertThat(number(quote.get("deliveredCost"))).isEqualByComparingTo("11344.98");
        assertThat(list(quote, "lines")).containsExactly(Map.of("name", "Test Hauler", "quantity", 2L,
                "unitPrice", new BigDecimal("7500.00"), "extension", new BigDecimal("15000.00")));
        // the scenario prices the materials and not the Hauler, so its lines share the total evenly
        assertThat(quote).containsEntry("pricedEvenly", true);
        // the same lines as the text the buyer gets
        assertThat(shared.of(owner, id, 1).text()).contains("Test Hauler: 2 \u00d7 7,500.00 = 15,000.00");
        @SuppressWarnings("unchecked")
        var inputs = (Map<String, Object>) quote.get("inputs");
        assertThat(list(inputs, "products")).singleElement().satisfies(row -> assertThat(row)
                .containsEntry("type", HAULER.value()).containsEntry("name", "Test Hauler"));
        assertThat(list(inputs, "prices")).extracting(row -> row.get("name")).contains("Tritanium");
        assertThat(list(inputs, "facilities")).singleElement().satisfies(row -> {
            assertThat(row).containsEntry("id", facility.value().toString());
            assertThat(number(row.get("systemCostIndexPercent"))).isEqualByComparingTo("2");
        });
        // the whole document can be written as JSON, with times as text
        assertThat(JsonMapper.shared().writeValueAsString(quote)).contains("\"asOf\":\"2026-11-18T12:00:00Z\"");
    }

    @Test
    void aQuoteStoredBeforeTheSkillsMovedToTheBuilderIsExportedWithItsNames() throws Exception {
        var sub = newSub();
        var owner = viewerFor(sub);
        var id = haulers.project(owner, haulers.azbel(owner, "2"), "Old", null);
        // the stored example buys nothing, so a bought part is put into it
        var stored = new String(getClass().getResourceAsStream("/documents/quote-inputs-v1.json").readAllBytes());
        var example = stored.replaceFirst("\"boughtParts\"\\s*:\\s*\\[\\s*]", "\"boughtParts\":[" + COMPONENT.value() + "]");
        assertThat(example).isNotEqualTo(stored);
        // and the price a buyer was given, which every issued quote has
        var priced = example.replaceFirst("\"quantity\"\\s*:\\s*2", "\"quantity\":2,\"unitPrice\":7500.00");
        assertThat(priced).isNotEqualTo(example);
        // with no costing, which a quote always has, so the delivered cost is empty here
        jdbc.sql("""
                INSERT INTO project_quote (project_id, number, mode, price, inputs_format_version, inputs)
                SELECT p.id, 1, 'margin', 15000, 1, CAST(:inputs AS jsonb) FROM project p WHERE p.public_id = :id
                """).param("id", id.value()).param("inputs", priced).update();

        var quote = section(sub, "quotes").getFirst();

        assertThat(quote).containsEntry("deliveredCost", null).containsEntry("expiresAt", null);
        @SuppressWarnings("unchecked")
        var inputs = (Map<String, Object>) quote.get("inputs");
        assertThat(list(inputs, "boughtParts")).containsExactly(Map.of("type", COMPONENT.value(), "name", "Test Component"));
        assertThat(list(list(inputs, "items").getFirst(), "skills")).isNotEmpty()
                .allSatisfy(skill -> assertThat(skill.get("name")).isNotNull());
    }

    @Test
    void anotherAccountsExportHoldsNoneOfIt() {
        var sub = newSub();
        var owner = viewerFor(sub);
        quoted(owner, haulers.azbel(owner, "2"), "Mine");
        var other = newSub();
        viewerFor(other);

        for (var name : new String[] {"facilities", "projects", "quotes"}) {
            assertThat(section(sub, name)).as(name).hasSize(1);
            assertThat(section(other, name)).as(name).isEmpty();
        }
    }

    @Test
    void theDefaultsAndAnalysesPointAtAFacilityByItsIdToo() {
        var sub = newSub();
        var owner = viewerFor(sub);
        var facility = haulers.azbel(owner, "2");
        var account = owner.accountId().value();
        jdbc.sql("""
                INSERT INTO project_default (owner_account_id, isk_per_hour, isk_per_cubic_meter, contract_fee, quote_mode,
                    margin_percent, premium_percent, quote_step, price_side, split_strategy, default_facility_id, industry_level,
                    advanced_industry_level, implant_time_percent)
                SELECT :owner, 0, 0, 0, 'margin', 20, 0, 0, 'sell', 'least_cost', id, 0, 0, 0 FROM facility WHERE public_id = :id
                """).param("owner", account).param("id", facility.value()).update();
        jdbc.sql("""
                INSERT INTO analysis (public_id, owner_account_id, name, facility_id, industry_level, advanced_industry_level,
                    implant_time_percent, isk_per_cubic_meter, material_price_side, parts_mode, selling_basis,
                    broker_fee_percent, sales_tax_percent, flat_fee)
                SELECT :public, :owner, 'A', id, 0, 0, 0, 0, 'sell', 'buy', 'none', 0, 0, 0 FROM facility WHERE public_id = :id
                """).param("public", UUID.randomUUID()).param("owner", account).param("id", facility.value()).update();

        assertThat(section(sub, "projectDefaults").getFirst()).containsEntry("defaultFacilityId", facility.value().toString());
        assertThat(section(sub, "analyses").getFirst()).containsEntry("facilityId", facility.value().toString());
    }
}
