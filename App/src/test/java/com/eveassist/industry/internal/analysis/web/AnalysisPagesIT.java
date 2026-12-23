package com.eveassist.industry.internal.analysis.web;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.csrf;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.oidcLogin;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.flash;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.redirectedUrl;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.eveassist.IntegrationTest;
import com.eveassist.identity.Viewer;
import com.eveassist.industry.AnalysisId;
import com.eveassist.industry.internal.analysis.application.AnalysisEditing;
import com.eveassist.industry.internal.analysis.application.AnalysisQueries;
import com.eveassist.industry.internal.analysis.domain.SellingBasis;
import com.eveassist.industry.internal.costing.domain.PartsMode;
import com.eveassist.industry.internal.project.defaults.application.ProjectDefaults;
import com.eveassist.industry.internal.project.domain.PriceSide;
import com.eveassist.industry.internal.project.domain.ProjectBuilder;
import com.eveassist.industry.internal.project.domain.ProjectConfig;
import com.eveassist.market.internal.MarketPriceRepository;
import com.eveassist.market.internal.SnapshotPrice;
import com.eveassist.market.internal.TradeHub;
import com.eveassist.sde.TypeId;
import java.math.BigDecimal;
import java.time.Instant;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;
import org.springframework.test.web.servlet.request.RequestPostProcessor;

/** The analysis pages: what they show, what each form does and what is refused. */
@AutoConfigureMockMvc
class AnalysisPagesIT extends IntegrationTest {

    @Autowired
    MockMvc mvc;

    @Autowired
    AnalysisEditing editing;

    @Autowired
    AnalysisQueries queries;

    @Autowired
    MarketPriceRepository snapshot;

    @Autowired
    ProjectDefaults defaults;

    @Autowired
    JdbcClient jdbc;

    @Autowired
    com.eveassist.industry.internal.project.application.ProjectRepository projects;

    @BeforeEach
    void jitaPrices() {
        for (var table : new String[] {"market_history", "market_history_fetch"}) {
            jdbc.sql("DELETE FROM " + table + " WHERE region_id = :region").param("region", TradeHub.JITA.regionId()).update();
        }
        jdbc.sql("DELETE FROM contract_public WHERE region_id = :region").param("region", TradeHub.JITA.regionId()).update();
        prices(Map.of(TRITANIUM, price("5"), PILOTS_MINERAL, price("10"), COMPONENT, price("200"), HAULER, price("5000")));
    }

    private static SnapshotPrice price(String both) {
        return new SnapshotPrice(new BigDecimal(both), new BigDecimal(both));
    }

    private void prices(Map<TypeId, SnapshotPrice> prices) {
        snapshot.replace(TradeHub.JITA.regionId(), prices, Instant.parse("2026-11-29T12:00:00Z"));
    }

    private RequestPostProcessor signedIn(String sub) {
        accounts.signedIn(sub, "Test Pilot");
        return oidcLogin().idToken(token -> token.subject(sub)).authorities(new SimpleGrantedAuthority("ROLE_USER"));
    }

    /** The page, which never shows a missing text. */
    private String page(String sub, String address) throws Exception {
        var html = mvc.perform(get(address).with(signedIn(sub))).andExpect(status().isOk()).andReturn().getResponse()
                .getContentAsString();
        assertThat(html).doesNotContain("??");
        return html;
    }

    private String page(String sub, AnalysisId id) throws Exception {
        return page(sub, "/analyses/" + id.value());
    }

    private MockHttpServletRequestBuilder posting(String sub, String address) {
        return post(address).with(signedIn(sub)).with(csrf());
    }

    private AnalysisId analysisOf(Viewer viewer, Integer... branches) {
        return editing.create(viewer, "Goods", Set.of(branches));
    }

    /** The settings form as a browser sends it: every field, each time. */
    private MockHttpServletRequestBuilder settings(String sub, AnalysisId id, String version, String facility) {
        return posting(sub, "/analyses/" + id.value() + "/settings").param("expectedVersion", version).param("branch", "1", "3")
                .param("facility", facility).param("materialPrice", "SPLIT").param("parts", "BUY").param("selling", "CONTRACT")
                .param("salesTaxPercent", "1.5").param("brokerFeePercent", "0.5").param("flatFee", "2500")
                .param("haulingPerCubicMeter", "300").param("industry", "5").param("advancedIndustry", "4")
                .param("implantTimePercent", "2");
    }

    private long projectsOf(Viewer viewer) {
        return jdbc.sql("SELECT count(*) FROM project WHERE owner_account_id = :owner").param("owner", viewer.accountId().value())
                .query(Long.class).single();
    }

    private static String address(AnalysisId id) {
        return "/analyses/" + id.value();
    }

    /** B opening A of documentation/mockups/analysis-start-project.html, with editable quantities (the developer, 2026-12-06). */
    @Test
    void theMarkedItemsStartAProjectAtTheQuantitiesTypedAndTheMarksStay() throws Exception {
        var sub = newSub();
        var viewer = viewerFor(sub);
        var id = analysisOf(viewer, 2);
        mvc.perform(posting(sub, address(id) + "/run"));
        assertThat(page(sub, id)).contains("id=\"start-bar\"", "id=\"start-dialog-body\"").containsPattern("id=\"start-bar\"[^>]*class=\"[^\"]*hidden");
        mvc.perform(posting(sub, address(id) + "/items/" + HAULER.value() + "/mark").param("marked", "true")).andExpect(status().isOk())
                .andExpect(org.springframework.test.web.servlet.result.MockMvcResultMatchers.content().string(
                        org.hamcrest.Matchers.containsString("id=\"start-bar\"")));
        assertThat(page(sub, id)).doesNotContainPattern("id=\"start-bar\"[^>]*class=\"[^\"]*hidden");

        var dialog = page(sub, address(id) + "/start-project");
        assertThat(dialog).contains("Start a project from 1 marked items", "Test Hauler", "name=\"quantity-" + HAULER.value() + "\"",
                "value=\"Goods – ");

        var location = mvc.perform(posting(sub, address(id) + "/start-project").param("name", " Haulers for Bob ")
                        .param("quantity-" + HAULER.value(), "7"))
                .andExpect(status().is3xxRedirection()).andReturn().getResponse().getRedirectedUrl();

        assertThat(location).startsWith("/projects/");
        var project = projects.find(viewer, new com.eveassist.industry.ProjectId(UUID.fromString(location.substring("/projects/".length()))))
                .orElseThrow();
        assertThat(project.name()).isEqualTo("Haulers for Bob");
        assertThat(project.products()).containsExactly(new com.eveassist.industry.internal.costing.domain.PlanProduct(HAULER, 7));
        assertThat(project.analysisFigures()).containsOnlyKeys(HAULER);
        assertThat(queries.marks(viewer, id)).containsOnlyKeys(HAULER.value());

        // a quantity out of range or a blank name starts nothing, and says why on the analysis's page
        mvc.perform(posting(sub, address(id) + "/start-project").param("name", "x").param("quantity-" + HAULER.value(), "-1"))
                .andExpect(redirectedUrl(address(id))).andExpect(flash().attribute("error", "quantity"));
        mvc.perform(posting(sub, address(id) + "/start-project").param("name", " ").param("quantity-" + HAULER.value(), "1"))
                .andExpect(redirectedUrl(address(id))).andExpect(flash().attribute("error", "projectName"));
        mvc.perform(posting(sub, address(id) + "/start-project").param("name", "x").param("quantity-" + HAULER.value(), "many"))
                .andExpect(redirectedUrl(address(id))).andExpect(flash().attribute("error", "invalid"));
        assertThat(projectsOf(viewer)).isEqualTo(1);

        // with nothing marked there is nothing to start
        mvc.perform(posting(sub, address(id) + "/items/" + HAULER.value() + "/mark").param("marked", "false"));
        mvc.perform(posting(sub, address(id) + "/start-project").param("name", "x")).andExpect(flash().attribute("error", "invalid"));
        assertThat(projectsOf(viewer)).isEqualTo(1);
    }

    /** A quantity of 0 leaves the item out, and a left-out item has no say in what the others buy (the developer, 2026-12-08). */
    @Test
    void aQuantityOfZeroLeavesTheItemOutOfTheProject() throws Exception {
        var sub = newSub();
        var viewer = viewerFor(sub);
        var id = analysisOf(viewer, 2);
        // the component is cheaper bought than built, so the hauler's analysis buys it
        prices(Map.of(TRITANIUM, price("5"), PILOTS_MINERAL, price("10"), COMPONENT, price("1"), HAULER, price("5000")));
        mvc.perform(posting(sub, address(id) + "/run"));
        for (var type : new TypeId[] {HAULER, COMPONENT}) {
            mvc.perform(posting(sub, address(id) + "/items/" + type.value() + "/mark").param("marked", "true"));
        }

        var location = mvc.perform(posting(sub, address(id) + "/start-project").param("name", "Haulers only")
                        .param("quantity-" + HAULER.value(), "3").param("quantity-" + COMPONENT.value(), "0"))
                .andExpect(status().is3xxRedirection()).andReturn().getResponse().getRedirectedUrl();

        assertThat(location).startsWith("/projects/");
        var project = projects.find(viewer, new com.eveassist.industry.ProjectId(UUID.fromString(location.substring("/projects/".length()))))
                .orElseThrow();
        assertThat(project.products()).containsExactly(new com.eveassist.industry.internal.costing.domain.PlanProduct(HAULER, 3));
        assertThat(project.analysisFigures()).containsOnlyKeys(HAULER);
        // had the component been a product, it would have been built; left out, it stays bought as the hauler's analysis had it
        assertThat(project.boughtParts()).contains(COMPONENT);
        assertThat(queries.marks(viewer, id)).containsOnlyKeys(HAULER.value(), COMPONENT.value());

        mvc.perform(posting(sub, address(id) + "/start-project").param("name", "Nothing")
                        .param("quantity-" + HAULER.value(), "0").param("quantity-" + COMPONENT.value(), "0"))
                .andExpect(redirectedUrl(address(id))).andExpect(flash().attribute("error", "noItems"));
        assertThat(projectsOf(viewer)).isEqualTo(1);
    }

    @Test
    void theListSaysThereAreNoneAndCreatingOneOpensItWithTheTreeToChooseFrom() throws Exception {
        var sub = newSub();
        assertThat(page(sub, "/analyses")).contains("id=\"no-analyses\"", "id=\"nav-analysis\"");

        var location = mvc.perform(posting(sub, "/analyses").param("name", "Frigates")).andExpect(status().is3xxRedirection())
                .andReturn().getResponse().getRedirectedUrl();

        var html = page(sub, location);
        // the section of the groups is open while nothing is chosen, and does not offer the empty branch
        assertThat(html).contains("Test Goods", "id=\"branch-2\"", "id=\"branch-1\"", "id=\"branch-4\"", "None chosen",
                "id=\"never-run\"", "Run analysis").doesNotContain("id=\"branch-3\"", "id=\"result-table\"");
        assertThat(html).containsPattern("(?s)<details id=\"groups-section\"[^>]*open=\"open\"");
        assertThat(page(sub, "/analyses")).contains("Frigates", "None chosen", "Not run yet");
    }

    @Test
    void aNameThatIsRefusedSaysSoAndMakesNothing() throws Exception {
        var sub = newSub();

        mvc.perform(posting(sub, "/analyses").param("name", "  ")).andExpect(redirectedUrl("/analyses"))
                .andExpect(flash().attribute("error", "name"));

        assertThat(queries.list(viewerFor(sub))).isEmpty();
    }

    @Test
    void savingStoresEveryFieldAndTheTickedBranches() throws Exception {
        var sub = newSub();
        var viewer = viewerFor(sub);
        // a skill the new analysis copies, which the page has no field for
        var skill = new TypeId(11442);
        defaults.save(viewer, ProjectConfig.defaults()
                .withBuilder(new ProjectBuilder(0, 0, BigDecimal.ZERO, Map.of(skill, 3))));
        var id = analysisOf(viewer, 2);
        var facility = UUID.randomUUID();
        jdbc.sql("WITH f AS (INSERT INTO facility (public_id, owner_account_id, name) VALUES (:id, :owner, 'Test Azbel') RETURNING id), s AS (INSERT INTO facility_service (facility_id, service) SELECT id, 'manufacturing_plant' FROM f) "
                + "INSERT INTO facility_index (facility_id, activity, index_percent) SELECT id, 'manufacturing', 0 FROM f")
                .param("id", facility).param("owner", viewer.accountId().value()).update();

        mvc.perform(settings(sub, id, "0", facility.toString()).param("researchFacility", facility.toString()))
                .andExpect(redirectedUrl(address(id))).andExpect(flash().attribute("done", "saved"));

        var saved = queries.get(viewer, id).analysis();
        assertThat(saved.branches()).containsExactlyInAnyOrder(1, 3);
        var chosen = saved.settings();
        assertThat(chosen.facility().value()).isEqualTo(facility);
        assertThat(chosen.researchFacility().value()).isEqualTo(facility);
        assertThat(chosen.materialPrice()).isEqualTo(PriceSide.SPLIT);
        assertThat(chosen.parts()).isEqualTo(PartsMode.BUY);
        assertThat(chosen.selling()).isEqualTo(SellingBasis.CONTRACT);
        assertThat(chosen.fees().salesTaxPercent()).isEqualByComparingTo("1.5");
        assertThat(chosen.fees().brokerFeePercent()).isEqualByComparingTo("0.5");
        assertThat(chosen.fees().flatFee()).isEqualByComparingTo("2500");
        assertThat(chosen.haulingPerCubicMeter()).isEqualByComparingTo("300");
        assertThat(chosen.builder().industry()).isEqualTo(5);
        assertThat(chosen.builder().advancedIndustry()).isEqualTo(4);
        assertThat(chosen.builder().implantTimePercent()).isEqualByComparingTo("2");
        assertThat(chosen.builder().skillLevels()).containsExactly(Map.entry(skill, 3));
        // branch 3 holds nothing to rank, so the tree does not offer it: it stays ticked, to be removed by hand
        assertThat(page(sub, id)).contains("id=\"missing-groups\"", "value=\"2500\"", "value=\"1.5\"", "Test Azbel", "Contract")
                // a manufacturing plant alone neither copies nor invents, which the research facility's list says
                .contains("id=\"research-facility\"").containsPattern("value=\"" + facility + "\"\\s+selected=\"selected\">Test Azbel \\(no copying or invention\\)");
    }

    @Test
    void whatCannotBeSavedSaysWhyAndChangesNothing() throws Exception {
        var sub = newSub();
        var viewer = viewerFor(sub);
        var id = analysisOf(viewer, 2);

        mvc.perform(settings(sub, id, "7", "")).andExpect(redirectedUrl(address(id))).andExpect(flash().attribute("error", "changed"));
        mvc.perform(settings(sub, id, "0", UUID.randomUUID().toString())).andExpect(flash().attribute("error", "facility"));
        mvc.perform(settings(sub, id, "0", "not-an-id")).andExpect(flash().attribute("error", "invalid"));
        mvc.perform(posting(sub, address(id) + "/settings").param("expectedVersion", "0")).andExpect(flash().attribute("error", "invalid"));
        mvc.perform(posting(sub, address(id) + "/rename").param("name", "")).andExpect(redirectedUrl(address(id)))
                .andExpect(flash().attribute("error", "name"));

        var analysis = queries.get(viewer, id).analysis();
        assertThat(analysis.version()).isZero();
        assertThat(analysis.name()).isEqualTo("Goods");
        mvc.perform(get(address(id)).with(signedIn(sub)).flashAttr("error", "changed"))
                .andExpect(status().isOk());
    }

    @Test
    void runningShowsTheResultByMarginAndAChangeSaysItIsOutOfDate() throws Exception {
        var sub = newSub();
        var viewer = viewerFor(sub);
        var id = analysisOf(viewer, 2);

        mvc.perform(posting(sub, address(id) + "/run")).andExpect(redirectedUrl(address(id)))
                .andExpect(flash().attribute("ran", 2));

        var html = page(sub, id);
        assertThat(html).contains("Showing 2 of 2 listed, from 2 items", "id=\"no-facility\"", "Run again", "prices of 2026-11-29 12:00 UTC")
                .doesNotContain("id=\"out-of-date\"", "id=\"show-more\"", "NO_FACILITY");
        assertThat(html.indexOf("id=\"item-1001\"")).isPositive().isLessThan(html.indexOf("id=\"item-1002\""));
        // 5,000 less 4.875% less 612 is 4,144.25, 82.9% of the price; amounts are shown in whole ISK (the developer, 2026-12-03)
        assertThat(html).contains("82.9%", ">4,144<", ">612<", ">5,000<").doesNotContain("4,144.25");

        mvc.perform(settings(sub, id, "0", ""));
        assertThat(page(sub, id)).contains("id=\"out-of-date\"", "Showing 2 of 2 listed, from 2 items");
        assertThat(page(sub, "/analyses")).contains("Out of date");
    }

    @Test
    void anUnpricedItemHasNoMarginAndNamesWhatIsMissing() throws Exception {
        var sub = newSub();
        var id = analysisOf(viewerFor(sub), 2);
        prices(Map.of(TRITANIUM, price("5"), COMPONENT, price("200"), HAULER, price("5000")));

        mvc.perform(posting(sub, address(id) + "/run"));

        assertThat(page(sub, id)).contains("no margin", "No price: Pilot&#39;s Mineral");
    }

    private MockHttpServletRequestBuilder filters(String sub, AnalysisId id, String days, String isk) {
        return posting(sub, address(id) + "/filters").param("minDaysTraded", days).param("minIskPerDay", isk);
    }

    @Test
    void theResultHasItsFiltersAndAChangeDrawsOnlyTheListAndIsKept() throws Exception {
        var sub = newSub();
        var viewer = viewerFor(sub);
        var id = analysisOf(viewer, 2, 4);
        prices(Map.of(TRITANIUM, price("5"), PILOTS_MINERAL, price("10"), COMPONENT, price("200"), HAULER, price("5000"),
                new TypeId(1022), price("1000")));
        mvc.perform(posting(sub, address(id) + "/run"));

        var html = page(sub, id);
        assertThat(html).contains("id=\"filter-form\"", "name=\"minDaysTraded\"", "value=\"10\"", "value=\"10000000\"",
                // branch 4's invented freighter has no sale price here, so it is listed without a margin
                "no history yet", "Showing 3 of 3 listed, from 4 items", "1 with unobtainable blueprints")
                .doesNotContain("id=\"item-1022\"");

        var list = mvc.perform(filters(sub, id, "0", "0").param("showUnobtainable", "true")).andExpect(status().isOk())
                .andReturn().getResponse().getContentAsString();

        // the list alone, without the page around it
        assertThat(list).contains("id=\"result-list\"", "id=\"item-1022\"", "Blueprint not obtainable: Zeta Drone",
                // the freighter without a margin is now left out: that box is not ticked
                "Showing 3 of 3 listed", "1 without a margin").doesNotContain("??", "<html", "id=\"filter-form\"");
        var kept = queries.get(viewer, id).analysis().filters();
        assertThat(kept.minDaysTraded()).isZero();
        assertThat(kept.showUnobtainable()).isTrue();
        // a box that is not ticked is not sent
        assertThat(kept.includeNoMargin()).isFalse();
        assertThat(page(sub, id)).contains("id=\"item-1022\"");
    }

    @Test
    void aFilterThatIsRefusedChangesNothingAndNoOneElsesCanBeChanged() throws Exception {
        var sub = newSub();
        var viewer = viewerFor(sub);
        var id = analysisOf(viewer, 2);

        mvc.perform(filters(sub, id, "16", "0")).andExpect(redirectedUrl(address(id)));
        mvc.perform(filters(sub, id, "1", "-1")).andExpect(redirectedUrl(address(id)));
        mvc.perform(filters(sub, id, "1", "1e19")).andExpect(redirectedUrl(address(id)));
        mvc.perform(posting(sub, address(id) + "/filters")).andExpect(redirectedUrl(address(id)));
        mvc.perform(filters(newSub(), id, "1", "1")).andExpect(status().isNotFound());

        assertThat(queries.get(viewer, id).analysis().filters().minDaysTraded()).isEqualTo(10);
    }

    @Test
    void aLongResultIsShownAPartAtATime() throws Exception {
        var sub = newSub();
        var id = analysisOf(viewerFor(sub), 2);
        mvc.perform(posting(sub, address(id) + "/run"));

        var first = page(sub, address(id) + "?show=1");

        assertThat(first).contains("Showing 1 of 2 listed, from 2 items", "id=\"show-more\"", "show=201", "id=\"item-1001\"")
                .doesNotContain("id=\"item-1002\"");
        assertThat(page(sub, address(id) + "?show=-5")).contains("Showing 0 of 2 listed, from 2 items");
    }

    /**
     * The developer ran every branch with a research facility that had no copying or invention index (2026-12-03): every
     * invented item was without a cost, said only at the end of the list in each row. It is said once above the list now,
     * with the fix.
     */
    @Test
    void whatTheResearchFacilityLacksIsSaidOnceAboveTheListWithWhereToFixIt() throws Exception {
        var sub = newSub();
        var viewer = viewerFor(sub);
        var id = analysisOf(viewer, 4);
        prices(Map.of(TRITANIUM, price("5"), new TypeId(4001), price("100"), new TypeId(4002), price("50"),
                new TypeId(1020), price("100000")));

        mvc.perform(posting(sub, address(id) + "/run"));
        var noResearch = page(sub, id);
        assertThat(noResearch).contains("id=\"research-notice\"",
                "1 invented item was run with no research facility").doesNotContain("id=\"research-fix\"");

        // a research facility that copies and invents, with no index typed for either
        var lab = UUID.randomUUID();
        jdbc.sql("WITH f AS (INSERT INTO facility (public_id, owner_account_id, name) VALUES (:id, :owner, 'Test Lab') RETURNING id) "
                        + "INSERT INTO facility_service (facility_id, service) SELECT id, s FROM f, unnest(ARRAY['research_lab', 'invention_lab']) s")
                .param("id", lab).param("owner", viewer.accountId().value()).update();
        var was = queries.get(viewer, id).analysis();
        editing.configure(viewer, id, was.version(), new com.eveassist.industry.internal.analysis.domain.AnalysisSettings(null,
                new com.eveassist.industry.FacilityId(lab), was.settings().builder(), was.settings().haulingPerCubicMeter(),
                was.settings().materialPrice(), was.settings().parts(), was.settings().selling(), was.settings().fees()), was.branches());
        mvc.perform(posting(sub, address(id) + "/run"));

        var gaps = page(sub, id);
        assertThat(gaps).contains("1 invented item has no cost: Test Lab has no invention cost index.",
                "1 invented item has no cost: Test Lab has no copying cost index.",
                "href=\"/facilities/" + lab + "\"", "Fix it on Test Lab")
                // the row counts both as one warning of no figure, said in its tooltip and in the row that opens
                .contains("data-category=\"NO_FIGURE\"", "No cost: research facility, see above")
                .doesNotContain("run with no research facility");
        assertThat(gaps.split("No cost: research facility, see above", -1)).hasSize(3);
    }

    /** Layout A of documentation/mockups/analysis-breakdown.html, chosen by the developer on 2026-12-03. */
    @Test
    void anItemsRowOpensOnWhyItsFiguresAreWhatTheyAreWithTheInventedCopyItIsBuiltFrom() throws Exception {
        var sub = newSub();
        var viewer = viewerFor(sub);
        var id = analysisOf(viewer, 4);
        prices(Map.of(TRITANIUM, price("5"), new TypeId(4001), price("100"), new TypeId(4002), price("50"),
                new TypeId(1020), price("100000"), new TypeId(1022), price("1000")));
        mvc.perform(posting(sub, address(id) + "/run"));

        assertThat(page(sub, id)).contains("data-expand=\"why-1020\"", "hx-get=\"/analyses/" + id.value() + "/items/1020\"",
                // the invention time is in the row that opens, not a column (the developer, 2026-12-03)
                "id=\"why-body-1020\"").doesNotContain("Invention time");

        var freighter = page(sub, address(id) + "/items/1020");
        assertThat(freighter).contains("id=\"invented-1020\"", "From the Test Hauler blueprint", "no decryptor", "Decryptor, None", "Runs a copy",
                "A run of the copy", "Invention time, expected", "Materials to buy", "Blueprint cost", "Zeta Freighter").doesNotContain("<html", "the cheapest of");
        // a level one item has no invented copy
        assertThat(page(sub, address(id) + "/items/1022")).doesNotContain("Invented copy").contains("Materials to buy");
        mvc.perform(get(address(id) + "/items/1020").with(signedIn(newSub()))).andExpect(status().isNotFound());
    }

    /** Layout B of documentation/mockups/analysis-sell-depth.html, chosen by the developer on 2026-12-04. */
    @Test
    void anItemsRowShowsWhatTheMarketSaidOfItsPriceWhenItRan() throws Exception {
        var sub = newSub();
        var viewer = viewerFor(sub);
        var id = analysisOf(viewer, 4);
        var read = Instant.parse("2026-11-29T12:00:00Z");
        snapshot.replace(TradeHub.JITA.regionId(), Map.of(TRITANIUM, price("5"), new TypeId(4001), price("100"), new TypeId(4002),
                price("50"), new TypeId(1022), price("1000")), Map.of(new TypeId(1022),
                new com.eveassist.market.SellDepth(3, read.minusSeconds(180), new java.math.BigDecimal("400.00"), 433L)), read);
        mvc.perform(posting(sub, address(id) + "/run"));

        var item = page(sub, address(id) + "/items/1022");
        assertThat(item).contains("id=\"market-check\"", "class=\"analysis-market\"", "Sell orders", "3m before the read",
                "Cheapest price", "400", "(40.0% of Jita)", "Units below Jita", ">433<", "Traded in The Forge, 15 days",
                "Average price", "Margin if sold at",
                "Jita, when run", "Cheapest elsewhere", "Traded average", "From the order book read at 2026-11-29 12:00 UTC", "<svg",
                "Jita 1.0k", "Elsewhere 400.00", "data-toggle-build", "Show how it is built",
                // the ladder says it is a log scale, in plain sight
                "<p class=\"text-xs opacity-70 -mt-2 mb-3\">Log scale: each step to the right is a multiple, not an amount.</p>")
                // the build is there, for the switch and the link to show
                .contains("class=\"analysis-build", "Cost of the runs").doesNotContain("no-market");
        // the list says what opening an item shows; the browser marks the choice
        assertThat(page(sub, id)).contains("Opening an item shows", "data-open-shows=\"market\"", "data-open-shows=\"build\"",
                "data-open-shows=\"both\"");

        // a breakdown stored before the market figures were kept has none, and shows its build whatever is chosen
        jdbc.sql("UPDATE analysis_result SET breakdown = breakdown - 'market' WHERE type_id = 1022"
                + " AND analysis_id = (SELECT id FROM analysis WHERE public_id = :id)").param("id", id.value()).update();
        assertThat(page(sub, address(id) + "/items/1022")).contains("no-market", "Cost of the runs").doesNotContain("market-check");
    }

    @Test
    void aRunWithoutMarketDataSaysSo() throws Exception {
        var sub = newSub();
        var id = analysisOf(viewerFor(sub), 2);
        prices(Map.of());

        mvc.perform(posting(sub, address(id) + "/run")).andExpect(redirectedUrl(address(id)))
                .andExpect(flash().attribute("error", "notReady"));
    }

    @Test
    void choosingASellingBasisGivesItsStartingFees() throws Exception {
        var sub = newSub();

        var market = page(sub, "/analyses/starting-fees?selling=SELL_ORDER");
        var contract = page(sub, "/analyses/starting-fees?selling=CONTRACT");

        assertThat(market).contains("id=\"fee-fields\"", "name=\"salesTaxPercent\" value=\"3.375\"",
                "name=\"brokerFeePercent\" value=\"1.5\"").containsPattern("name=\"flatFee\"[^>]*value=\"0\"");
        assertThat(contract).contains("name=\"salesTaxPercent\" value=\"0\"").containsPattern("name=\"flatFee\"[^>]*value=\"10000\"");
    }

    @Test
    void renamingAndDeletingWork() throws Exception {
        var sub = newSub();
        var viewer = viewerFor(sub);
        var id = analysisOf(viewer, 2);

        mvc.perform(posting(sub, address(id) + "/rename").param("name", "Ships")).andExpect(redirectedUrl(address(id)));
        assertThat(page(sub, id)).contains("Ships");
        mvc.perform(posting(sub, address(id) + "/delete")).andExpect(redirectedUrl("/analyses"));

        assertThat(queries.list(viewer)).isEmpty();
    }

    @Test
    void anotherAccountsAnalysisIsNotFoundByAnyAddress() throws Exception {
        var owner = viewerFor(newSub());
        var id = analysisOf(owner, 2);
        var other = newSub();

        mvc.perform(get(address(id)).with(signedIn(other))).andExpect(status().isNotFound());
        mvc.perform(settings(other, id, "0", "")).andExpect(status().isNotFound());
        mvc.perform(posting(other, address(id) + "/rename").param("name", "Theirs")).andExpect(status().isNotFound());
        mvc.perform(posting(other, address(id) + "/run")).andExpect(status().isNotFound());
        mvc.perform(posting(other, address(id) + "/delete")).andExpect(status().isNotFound());

        assertThat(queries.get(owner, id).analysis().name()).isEqualTo("Goods");
        assertThat(queries.get(owner, id).lastRun()).isNull();
    }

    /** "Gallente" alone told nothing: a group is named with its parent, as in the market tree (the developer, 2026-12-06). */
    @Test
    void aChosenGroupIsNamedWithItsParentOnTheListAndOnThePage() throws Exception {
        var sub = newSub();
        var viewer = viewerFor(sub);
        // the fixture's "Test Branch" is in "Test Goods", which is a top group: that one is named alone
        var inside = analysisOf(viewer, 1);
        var top = analysisOf(viewer, 4);

        assertThat(page(sub, "/analyses")).contains("Test Goods-Test Branch", "Other Goods");
        assertThat(page(sub, "/analyses")).doesNotContainPattern("(?<!-)>Test Branch<");
        assertThat(page(sub, address(inside))).contains("Test Goods-Test Branch");
        assertThat(page(sub, address(top))).contains("Other Goods").doesNotContain("-Other Goods");
    }

    @Test
    void aVisitorIsAskedToSignIn() throws Exception {
        mvc.perform(get("/analyses")).andExpect(status().is3xxRedirection());
    }
}
