package com.eveassist.industry.internal.project.web;

import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.containsString;
import static org.hamcrest.Matchers.not;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.csrf;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.oidcLogin;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.flash;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.redirectedUrl;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.eveassist.IntegrationTest;
import com.eveassist.industry.PlanId;
import com.eveassist.industry.ProjectId;
import com.eveassist.industry.internal.plan.application.AddProductCommand;
import com.eveassist.industry.internal.plan.application.CreatePlanCommand;
import com.eveassist.industry.internal.project.quote.application.IssueQuoteCommand;
import com.eveassist.industry.internal.plan.application.PlanEditing;
import com.eveassist.industry.internal.plan.application.PlanEntry;
import com.eveassist.industry.internal.project.quote.application.ProjectQuoting;
import com.eveassist.market.AdjustedPriceService;
import java.time.Instant;
import java.time.LocalDate;
import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.test.web.servlet.request.RequestPostProcessor;

/**
 * One project's page with each state it has to show and each change it takes, because Thymeleaf checks nothing when the code compiles. The
 * project is two Haulers started from a plan, in a facility the test inserts, as {@code TwoHaulers} does for the use-case tests.
 */
@AutoConfigureMockMvc
class ProjectPagesIT extends IntegrationTest {

    @Autowired
    MockMvc mvc;

    @Autowired
    PlanEditing planEditing;

    @Autowired
    PlanEntry planEntry;

    @Autowired
    ProjectQuoting quoting;

    @Autowired
    AdjustedPriceService adjusted;

    @Autowired
    JdbcClient jdbc;

    @BeforeEach
    void adjustedPrices() {
        esi.adjustedPrice(TRITANIUM.value(), "4");
        esi.adjustedPrice(PILOTS_MINERAL.value(), "8");
        esi.adjustedPrice(COMPONENT.value(), "100");
        adjusted.refresh();
    }

    private RequestPostProcessor signedIn(String sub) {
        accounts.signedIn(sub, "Test Pilot");
        return oidcLogin().idToken(token -> token.subject(sub)).authorities(new SimpleGrantedAuthority("ROLE_USER"));
    }

    private static ResultActions rendered(ResultActions result) throws Exception {
        return result.andExpect(content().string(not(containsString("??"))));
    }

    private PlanId planWithAHauler(String sub) {
        var viewer = viewerFor(sub);
        var id = planEditing.create(viewer, new CreatePlanCommand("Haulers"));
        planEntry.addProduct(viewer, new AddProductCommand(id, HAULER, 1));
        return id;
    }

    /** Starts a project the way the list page does, which costs it, and answers with its id. */
    private UUID started(String sub) throws Exception {
        var plan = planWithAHauler(sub);
        var location = mvc.perform(post("/projects").param("plan", plan.value().toString()).with(signedIn(sub)).with(csrf()))
                .andReturn().getResponse().getRedirectedUrl();
        return UUID.fromString(location.substring("/projects/".length()));
    }

    private UUID azbel(String sub) {
        var viewer = viewerFor(sub);
        var id = UUID.randomUUID();
        jdbc.sql("""
                WITH f AS (INSERT INTO facility (public_id, owner_account_id, name, structure_material_percent,
                    structure_time_percent, structure_cost_percent, scc_surcharge_percent)
                VALUES (:id, :owner, 'Test Azbel', 1, 20, 4, 4) RETURNING id), s AS (INSERT INTO facility_service (facility_id, service) SELECT id, 'manufacturing_plant' FROM f)
                INSERT INTO facility_index (facility_id, activity, index_percent) SELECT id, 'manufacturing', 2 FROM f
                """).param("id", id).param("owner", viewer.accountId().value()).update();
        return id;
    }

    private long versionOf(UUID id) {
        return jdbc.sql("SELECT version FROM project WHERE public_id = :id").param("id", id).query(Long.class).single();
    }

    private ResultActions page(String sub, UUID id) throws Exception {
        return rendered(mvc.perform(get("/projects/" + id).with(signedIn(sub))));
    }

    /** A costed project in the facility, ready to be quoted. */
    private UUID quotable(String sub) throws Exception {
        var id = started(sub);
        var facility = azbel(sub);
        mvc.perform(post("/projects/" + id + "/config").param("expectedVersion", String.valueOf(versionOf(id)))
                .param("defaultFacility", facility.toString()).with(signedIn(sub)).with(csrf())).andExpect(status().is3xxRedirection());
        mvc.perform(post("/projects/" + id + "/cost").with(signedIn(sub)).with(csrf())).andExpect(status().is3xxRedirection());
        return id;
    }

    @Test
    void aCostedProjectShowsItsCostItsQuoteItsItemsAndWhatBlocksTheQuote() throws Exception {
        var sub = newSub();
        var id = started(sub);

        page(sub, id).andExpect(status().isOk())
                .andExpect(content().string(containsString("id=\"state-badge\"")))
                .andExpect(content().string(containsString("id=\"delivered-cost-total\"")))
                .andExpect(content().string(containsString("id=\"quote-price\"")))
                .andExpect(content().string(containsString("id=\"item-" + HAULER.value() + "\"")))
                // no facility was chosen, so the costing warns and the quote cannot be issued
                .andExpect(content().string(containsString("id=\"warnings\"")))
                .andExpect(content().string(containsString("id=\"cannot-issue\"")))
                .andExpect(content().string(containsString("id=\"defaults-hint-no_facility-")))
                // no facility yet: the way to make one is the last entry of the Default facility dropdown, which leads to the Facilities page
                .andExpect(content().string(containsString("value=\"__new\"")))
                .andExpect(content().string(containsString("data-goto=\"/facilities?project=" + id + "\"")))
                .andExpect(content().string(not(containsString("data-section=\"facilities\""))))
                // a costing that is current can still be made again, because prices and indices move: from the header, and nowhere else
                .andExpect(content().string(containsString("id=\"cost-it-current\"")))
                .andExpect(content().string(not(containsString("id=\"recost\""))));
    }

    @Test
    void anotherAccountsProjectAndAMissingOneAreNotFound() throws Exception {
        var id = started(newSub());

        mvc.perform(get("/projects/" + id).with(signedIn(newSub()))).andExpect(status().isNotFound());
        mvc.perform(get("/projects/" + UUID.randomUUID()).with(signedIn(newSub()))).andExpect(status().isNotFound());
    }

    @Test
    void changingASettingMakesTheCostingOutOfDateUntilItIsCostedAgain() throws Exception {
        var sub = newSub();
        var id = quotable(sub);
        page(sub, id).andExpect(content().string(not(containsString("id=\"banner-stale\""))))
                .andExpect(content().string(not(containsString("id=\"cannot-issue\""))));

        mvc.perform(post("/projects/" + id + "/config").param("expectedVersion", String.valueOf(versionOf(id)))
                        .param("mode", "MARGIN").param("marginPercent", "25").with(signedIn(sub)).with(csrf()))
                .andExpect(redirectedUrl("/projects/" + id));
        page(sub, id).andExpect(content().string(containsString("id=\"banner-stale\"")))
                .andExpect(content().string(containsString("You changed something after the last costing.")))
                .andExpect(content().string(containsString("id=\"out-of-date-badge\"")))
                .andExpect(content().string(containsString("id=\"cannot-issue\"")))
                .andExpect(content().string(containsString("value=\"25\"")));

        mvc.perform(post("/projects/" + id + "/cost").with(signedIn(sub)).with(csrf()));
        page(sub, id).andExpect(content().string(not(containsString("id=\"banner-stale\""))))
                .andExpect(content().string(not(containsString("id=\"cannot-issue\""))));
    }

    @Test
    void aValueTheDomainRefusesComesBackAsAMessageAndSavesNothing() throws Exception {
        var sub = newSub();
        var id = quotable(sub);
        var before = versionOf(id);

        mvc.perform(post("/projects/" + id + "/config").param("expectedVersion", String.valueOf(before))
                        .param("marginPercent", "100").with(signedIn(sub)).with(csrf()))
                .andExpect(redirectedUrl("/projects/" + id)).andExpect(flash().attribute("error", "invalid"));
        mvc.perform(post("/projects/" + id + "/config").param("expectedVersion", String.valueOf(before))
                        .param("marginPercent", "abc").with(signedIn(sub)).with(csrf()))
                .andExpect(redirectedUrl("/projects/" + id)).andExpect(flash().attribute("error", "invalid"));
        mvc.perform(post("/projects/" + id + "/items/" + HAULER.value()).param("expectedVersion", String.valueOf(before))
                        .param("me", "11").param("te", "20").with(signedIn(sub)).with(csrf()))
                .andExpect(redirectedUrl("/projects/" + id)).andExpect(flash().attribute("error", "invalid"));
        org.assertj.core.api.Assertions.assertThat(versionOf(id)).isEqualTo(before);
    }

    @Test
    void aChangeFromAnOldPageIsRefusedAsAConflict() throws Exception {
        var sub = newSub();
        var id = quotable(sub);

        mvc.perform(post("/projects/" + id + "/config").param("expectedVersion", String.valueOf(versionOf(id) - 1))
                        .param("marginPercent", "30").with(signedIn(sub)).with(csrf()))
                .andExpect(redirectedUrl("/projects/" + id)).andExpect(flash().attribute("error", "changed"));
    }

    /**
     * A new project builds the Zeta Freighter from invented copies: the page names why it cannot be quoted (no research facility, not
     * that the invention is an estimate, since that warning went on 2026-12-06), and saving the item's
     * typed ME and TE keeps it invented, with its decryptor choice.
     */
    @Test
    void anInventedItemIsWarnedOfAndStaysInventedWhenItsFormIsSaved() throws Exception {
        var sub = newSub();
        var viewer = viewerFor(sub);
        var freighter = new com.eveassist.sde.TypeId(1020);
        var plan = planEditing.create(viewer, new CreatePlanCommand("Freighters"));
        planEntry.addProduct(viewer, new AddProductCommand(plan, freighter, 1));
        var location = mvc.perform(post("/projects").param("plan", plan.value().toString()).with(signedIn(sub)).with(csrf()))
                .andReturn().getResponse().getRedirectedUrl();
        var id = UUID.fromString(location.substring("/projects/".length()));

        page(sub, id).andExpect(content().string(not(containsString("whose cost is an expectation"))))
                .andExpect(content().string(containsString("No research facility for Zeta Freighter")))
                // the warning says where new projects get theirs: a project keeps the values it started with
                .andExpect(content().string(containsString("id=\"defaults-hint-no_research_facility-1020\"")))
                .andExpect(content().string(containsString("New projects start from your")))
                .andExpect(content().string(containsString("href=\"/project-defaults\"")));

        mvc.perform(post("/projects/" + id + "/items/" + freighter.value()).param("expectedVersion", String.valueOf(versionOf(id)))
                        .param("me", "8").param("te", "16").with(signedIn(sub)).with(csrf()))
                .andExpect(redirectedUrl("/projects/" + id)).andExpect(flash().attributeCount(0));
        org.assertj.core.api.Assertions.assertThat(jdbc.sql("""
                SELECT i.blueprint_kind || ' ' || i.decryptor_choice || ' ' || i.me FROM project_item i JOIN project p ON p.id = i.project_id
                WHERE p.public_id = :id AND i.type_id = 1020
                """).param("id", id).query(String.class).single()).isEqualTo("invented cheapest 8");
    }

    @Autowired
    com.eveassist.industry.internal.project.application.ProjectEditing projectEditing;

    @Autowired
    com.eveassist.industry.internal.project.application.ProjectRepository projectRepository;

    private static com.eveassist.market.JitaQuote quote(int type, String price) {
        return new com.eveassist.market.JitaQuote(new com.eveassist.sde.TypeId(type), new java.math.BigDecimal(price),
                new java.math.BigDecimal(price), Instant.now());
    }

    /**
     * A Draft of one Zeta Freighter (1020), whose blueprint is invented, costed: Tritanium, the datacores (4001, 4002), the Accelerant
     * (4101, cheap enough to be the cheapest choice) and a contract copy of the Zeta Drone Blueprint (2022) are priced.
     */
    private UUID inventedFreighter(String sub) throws Exception {
        var viewer = viewerFor(sub);
        var id = projectRepository.create(viewer, "Invented", null);
        projectEditing.addProduct(viewer, new com.eveassist.industry.internal.project.application.AddProjectProductCommand(id,
                new com.eveassist.sde.TypeId(1020), 1, 0), java.util.Map.of(new com.eveassist.sde.TypeId(TRITANIUM.value()),
                quote(TRITANIUM.value(), "5"), new com.eveassist.sde.TypeId(4001), quote(4001, "100000"),
                new com.eveassist.sde.TypeId(4002), quote(4002, "50000"), new com.eveassist.sde.TypeId(4101), quote(4101, "10"),
                new com.eveassist.sde.TypeId(2022), quote(2022, "10")));
        mvc.perform(post("/projects/" + id.value() + "/cost").with(signedIn(sub)).with(csrf())).andExpect(status().is3xxRedirection());
        return id.value();
    }

    private String freighterItem(UUID id) {
        return jdbc.sql("""
                SELECT i.blueprint_kind || ' ' || coalesce(i.decryptor_choice, '-') || ' ' || coalesce(i.decryptor_type_id::text, '-')
                    || ' ' || i.me FROM project_item i JOIN project p ON p.id = i.project_id WHERE p.public_id = :id AND i.type_id = 1020
                """).param("id", id).query(String.class).single();
    }

    private ResultActions saveFreighter(String sub, UUID id, String... params) throws Exception {
        var request = post("/projects/" + id + "/items/1020").param("expectedVersion", String.valueOf(versionOf(id)));
        for (int i = 0; i < params.length; i += 2) {
            request.param(params[i], params[i + 1]);
        }
        return mvc.perform(request.with(signedIn(sub)).with(csrf()));
    }

    /**
     * An invented item shows its copy's ME and TE and cost a run, read-only, a decryptor choice that names what "cheapest" chose,
     * the breakdown under its row and the expected invention time; it has no typed ME, TE or cost to type.
     */
    @Test
    void anInventedItemShowsItsCopyFromTheLastCosting() throws Exception {
        var sub = newSub();
        var id = inventedFreighter(sub);

        page(sub, id)
                .andExpect(content().string(containsString("value=\"invented\" form=\"item-form-1020\" aria-label=\"Invented\" checked")))
                .andExpect(content().string(containsString("id=\"decryptor-1020\"")))
                .andExpect(content().string(containsString("Cheapest (Accelerant Decryptor)")))
                .andExpect(content().string(containsString("id=\"invention-1020\"")))
                .andExpect(content().string(containsString("Zeta Drone Blueprint (contract copy)")))
                .andExpect(content().string(containsString("id=\"invention-time\"")))
                .andExpect(content().string(not(containsString("Nothing chosen"))))
                // the typed fields are in the row too, hidden while the item is invented, so that pressing Typed can show them at once
                .andExpect(content().string(containsString("class=\"num hidden group-has-[input[name=blueprintSource][value=typed]:checked]/bp:table-cell\"")));
    }

    /** The Blueprint column turns an invented item typed and back, and the decryptor is chosen in its row. */
    @Test
    void anItemIsTurnedTypedAndInventedAgainAndItsDecryptorIsChosen() throws Exception {
        var sub = newSub();
        var id = inventedFreighter(sub);

        saveFreighter(sub, id, "blueprintSource", "typed", "me", "8", "te", "16", "blueprintCostPerRun", "0", "facility", "")
                .andExpect(redirectedUrl("/projects/" + id)).andExpect(flash().attributeCount(0));
        assertThat(freighterItem(id)).isEqualTo("typed - - 8");
        page(sub, id).andExpect(content().string(containsString("value=\"typed\" form=\"item-form-1020\" aria-label=\"Typed\" checked")))
                .andExpect(content().string(containsString("name=\"me\" value=\"8\"")));

        // back to invented: the typed ME is kept for later, and the choice starts at the cheapest
        saveFreighter(sub, id, "blueprintSource", "invented", "facility", "").andExpect(flash().attributeCount(0));
        assertThat(freighterItem(id)).isEqualTo("invented cheapest - 8");

        saveFreighter(sub, id, "blueprintSource", "invented", "decryptor", "4101", "facility", "").andExpect(flash().attributeCount(0));
        assertThat(freighterItem(id)).isEqualTo("invented chosen 4101 8");
        page(sub, id).andExpect(content().string(containsString("value=\"4101\" selected")));
        // a form that sends no decryptor keeps the one chosen
        saveFreighter(sub, id, "facility", "").andExpect(flash().attributeCount(0));
        assertThat(freighterItem(id)).isEqualTo("invented chosen 4101 8");

        saveFreighter(sub, id, "blueprintSource", "invented", "decryptor", "none", "facility", "").andExpect(flash().attributeCount(0));
        assertThat(freighterItem(id)).isEqualTo("invented none - 8");
    }

    /** A decryptor that is not one, and an invented blueprint for an item whose blueprint is not invented, are refused. */
    @Test
    void aDecryptorThatIsNotOneAndInventingAnItemThatIsNotInventedAreRefused() throws Exception {
        var sub = newSub();
        var id = inventedFreighter(sub);
        var before = versionOf(id);

        saveFreighter(sub, id, "decryptor", "4001", "facility", "").andExpect(flash().attribute("error", "invalid"));
        saveFreighter(sub, id, "decryptor", "accelerant", "facility", "").andExpect(flash().attribute("error", "invalid"));
        saveFreighter(sub, id, "decryptor", "4102", "facility", "").andExpect(flash().attribute("error", "invalid"));
        assertThat(versionOf(id)).isEqualTo(before);

        var hauler = quotable(sub);
        var haulerVersion = versionOf(hauler);
        mvc.perform(post("/projects/" + hauler + "/items/" + HAULER.value()).param("expectedVersion", String.valueOf(haulerVersion))
                        .param("blueprintSource", "invented").param("facility", "").with(signedIn(sub)).with(csrf()))
                .andExpect(flash().attribute("error", "invalid"));
        assertThat(versionOf(hauler)).isEqualTo(haulerVersion);
        page(sub, hauler).andExpect(content().string(not(containsString("value=\"invented\""))));
    }

    /** A laboratory that copies and invents. */
    private UUID laboratory(String sub) {
        var id = UUID.randomUUID();
        jdbc.sql("""
                WITH f AS (INSERT INTO facility (public_id, owner_account_id, name, scc_surcharge_percent) VALUES (:id, :owner, 'Test Lab', 4)
                    RETURNING id)
                INSERT INTO facility_service (facility_id, service) SELECT id, s FROM f, unnest(ARRAY['research_lab', 'invention_lab']) s
                """).param("id", id).param("owner", viewerFor(sub).accountId().value()).update();
        return id;
    }

    private String researchFacilityOf(UUID id) {
        return jdbc.sql("""
                SELECT coalesce(f.public_id::text, '-') FROM project p LEFT JOIN facility f ON f.id = p.research_facility_id WHERE p.public_id = :id
                """).param("id", id).query(String.class).single();
    }

    /**
     * The research facility is chosen in Settings, beside the default facility; one that neither copies nor invents is marked, and a
     * form without the field (the quote card's) leaves it.
     */
    @Test
    void theResearchFacilityIsChosenInSettingsAndOneThatCannotResearchIsMarked() throws Exception {
        var sub = newSub();
        var id = started(sub);
        var azbel = azbel(sub);
        var lab = laboratory(sub);

        page(sub, id).andExpect(content().string(containsString("Test Azbel \u2014 does not copy or invent")))
                .andExpect(content().string(containsString("No research facility: invented items are costed without")));

        mvc.perform(post("/projects/" + id + "/config").param("expectedVersion", String.valueOf(versionOf(id)))
                .param("researchFacility", lab.toString()).with(signedIn(sub)).with(csrf())).andExpect(flash().attributeCount(0));
        assertThat(researchFacilityOf(id)).isEqualTo(lab.toString());
        page(sub, id).andExpect(content().string(not(containsString("id=\"research-facility-note\""))));

        mvc.perform(post("/projects/" + id + "/config").param("expectedVersion", String.valueOf(versionOf(id)))
                .param("marginPercent", "25").with(signedIn(sub)).with(csrf())).andExpect(flash().attributeCount(0));
        assertThat(researchFacilityOf(id)).isEqualTo(lab.toString());

        mvc.perform(post("/projects/" + id + "/config").param("expectedVersion", String.valueOf(versionOf(id)))
                .param("researchFacility", azbel.toString()).with(signedIn(sub)).with(csrf())).andExpect(flash().attributeCount(0));
        page(sub, id).andExpect(content().string(containsString("This facility runs neither copying nor invention")));

        mvc.perform(post("/projects/" + id + "/config").param("expectedVersion", String.valueOf(versionOf(id)))
                .param("researchFacility", "").with(signedIn(sub)).with(csrf())).andExpect(flash().attributeCount(0));
        assertThat(researchFacilityOf(id)).isEqualTo("-");

        mvc.perform(post("/projects/" + id + "/config").param("expectedVersion", String.valueOf(versionOf(id)))
                .param("researchFacility", "not-an-id").with(signedIn(sub)).with(csrf())).andExpect(flash().attribute("error", "invalid"));
    }

    @Test
    void anItemsMeAndTeAreSavedAndShownAgain() throws Exception {
        var sub = newSub();
        var id = quotable(sub);

        mvc.perform(post("/projects/" + id + "/items/" + HAULER.value()).param("expectedVersion", String.valueOf(versionOf(id)))
                        .param("me", "8").param("te", "16").param("facility", "").param("blueprintCostPerRun", "1500")
                        .with(signedIn(sub)).with(csrf()))
                .andExpect(redirectedUrl("/projects/" + id));
        page(sub, id).andExpect(content().string(containsString("name=\"me\" value=\"8\"")))
                .andExpect(content().string(containsString("name=\"te\" value=\"16\"")))
                .andExpect(content().string(containsString("value=\"1500\"")))
                .andExpect(content().string(containsString("id=\"banner-stale\"")));
    }

    @Test
    void issuingAQuoteFreezesTheProjectAndANewVersionOpensItAgain() throws Exception {
        var sub = newSub();
        var id = quotable(sub);

        mvc.perform(post("/projects/" + id + "/quotes").param("expectedVersion", String.valueOf(versionOf(id)))
                        .param("buyer", "Kestrel <b>Dawn</b>").param("note", "By contract")
                        .param("expires", LocalDate.now().plusDays(7).toString()).with(signedIn(sub)).with(csrf()))
                .andExpect(redirectedUrl("/projects/" + id));
        page(sub, id).andExpect(content().string(containsString("id=\"banner-quoted\"")))
                .andExpect(content().string(not(containsString("id=\"cost-it"))))
                .andExpect(content().string(containsString("id=\"quote-1\"")))
                .andExpect(content().string(containsString("Kestrel &lt;b&gt;Dawn&lt;/b&gt;")))
                .andExpect(content().string(not(containsString("<b>Dawn</b>"))))
                .andExpect(content().string(not(containsString("id=\"issue-form\""))))
                .andExpect(content().string(containsString("id=\"new-version-1\"")));

        // a quoted project cannot be changed, whatever a form sends
        mvc.perform(post("/projects/" + id + "/config").param("expectedVersion", String.valueOf(versionOf(id)))
                        .param("marginPercent", "30").with(signedIn(sub)).with(csrf()))
                .andExpect(flash().attribute("error", "locked"));

        mvc.perform(post("/projects/" + id + "/quotes/1/new-version").param("expectedVersion", String.valueOf(versionOf(id)))
                        .with(signedIn(sub)).with(csrf()))
                .andExpect(redirectedUrl("/projects/" + id));
        page(sub, id).andExpect(content().string(not(containsString("id=\"banner-quoted\""))))
                .andExpect(content().string(containsString("id=\"banner-uncosted\"")));
    }

    @Test
    void aQuoteCannotBeIssuedFromAnOutOfDateCostingNorWithAnExpiryInThePast() throws Exception {
        var sub = newSub();
        var id = quotable(sub);
        mvc.perform(post("/projects/" + id + "/quotes").param("expectedVersion", String.valueOf(versionOf(id)))
                        .param("expires", LocalDate.now().minusDays(1).toString()).with(signedIn(sub)).with(csrf()))
                .andExpect(flash().attribute("error", "invalidQuote"));

        mvc.perform(post("/projects/" + id + "/config").param("expectedVersion", String.valueOf(versionOf(id)))
                .param("marginPercent", "30").with(signedIn(sub)).with(csrf()));
        mvc.perform(post("/projects/" + id + "/quotes").param("expectedVersion", String.valueOf(versionOf(id)))
                        .with(signedIn(sub)).with(csrf()))
                .andExpect(flash().attribute("error", "outOfDate"));
    }

    @Test
    void aQuoteThatHasRunOutIsShownAsExpiredAndDeletingTheOnlyQuoteReopensTheProject() throws Exception {
        var sub = newSub();
        var id = quotable(sub);
        // an issued quote is frozen in the database, so it cannot be backdated: this one runs out a second after it is issued
        quoting.issue(viewerFor(sub), new IssueQuoteCommand(new ProjectId(id), versionOf(id), "Buyer", null,
                Instant.now().plusSeconds(1)));
        Thread.sleep(1_500);

        page(sub, id).andExpect(content().string(containsString("id=\"banner-expired\"")));

        mvc.perform(post("/projects/" + id + "/quotes/1/delete").with(signedIn(sub)).with(csrf()))
                .andExpect(redirectedUrl("/projects/" + id));
        page(sub, id).andExpect(content().string(not(containsString("id=\"quote-1\""))))
                .andExpect(content().string(not(containsString("id=\"banner-expired\""))))
                .andExpect(content().string(containsString("id=\"issue-form\"")));
    }

    @Test
    void costingAProjectWithNoProductsSaysSo() throws Exception {
        var sub = newSub();
        var viewer = viewerFor(sub);
        var empty = planEditing.create(viewer, new CreatePlanCommand("Empty"));
        var location = mvc.perform(post("/projects").param("plan", empty.value().toString()).with(signedIn(sub)).with(csrf()))
                .andReturn().getResponse().getRedirectedUrl();
        var id = UUID.fromString(location.substring("/projects/".length()));

        page(sub, id).andExpect(content().string(containsString("id=\"banner-uncosted\"")))
                .andExpect(content().string(containsString("id=\"no-price\"")));
        mvc.perform(post("/projects/" + id + "/cost").with(signedIn(sub)).with(csrf()))
                .andExpect(flash().attribute("error", "nothingToCost"));
    }

    /** Reading G16: the game counts a material ESI gives no adjusted price as 0, so the cost is right and the quote is not blocked. */
    @Test
    void aMaterialWithNoAdjustedPriceIsNamedInANoticeAndTheQuoteCanStillBeIssued() throws Exception {
        var sub = newSub();
        esi.reset();
        esi.adjustedPrice(TRITANIUM.value(), "4");
        esi.adjustedPrice(COMPONENT.value(), "100");
        adjusted.refresh();
        var id = quotable(sub);

        page(sub, id).andExpect(content().string(containsString("id=\"warnings\"")))
                .andExpect(content().string(containsString("No adjusted price for Pilot&#39;s Mineral. This only affects the job install cost.")))
                .andExpect(content().string(not(containsString("id=\"cannot-issue\""))))
                .andExpect(content().string(not(containsString("id=\"banner-stale\""))));
        mvc.perform(post("/projects/" + id + "/quotes").param("expectedVersion", String.valueOf(versionOf(id)))
                        .with(signedIn(sub)).with(csrf()))
                .andExpect(redirectedUrl("/projects/" + id));
        page(sub, id).andExpect(content().string(containsString("id=\"banner-quoted\"")));
    }

    // ---- sections and anchors ----

    private static org.hamcrest.Matcher<String> tagOf(String id, String attribute) {
        // the tag is one line, and its class list holds a ">" (an arbitrary variant), so the tag is read to the end of the line
        return org.hamcrest.Matchers.matchesPattern("(?s).*<details id=\"" + id + "\"[^\\n]*" + attribute + "[^\\n]*\\n.*");
    }

    @Test
    void everyLeftHandSectionCanBeClosedAndTheRightHandCardCannot() throws Exception {
        var sub = newSub();
        var id = quotable(sub);

        var result = page(sub, id);
        for (var section : List.of("settings", "items", "jobs", "delivered-cost")) {
            result.andExpect(content().string(tagOf(section, "data-section=\"" + section + "\"")));
        }
        // the quote card is the part that stays in view, so it is not a section
        result.andExpect(content().string(not(containsString("data-section=\"quote-card\""))));
    }

    /** The attribute the page sends an open section with, bare (the warnings) or as open="open" (a section opened after a refused change). */
    private static final String OPEN = "\\sopen(?:[\\s=>])";

    @Test
    void sectionsStartClosedExceptTheOneWithWarnings() throws Exception {
        var sub = newSub();
        var id = started(sub);

        var result = page(sub, id).andExpect(content().string(tagOf("warnings", OPEN)));
        for (var section : List.of("settings", "items", "jobs", "delivered-cost")) {
            result.andExpect(content().string(not(tagOf(section, OPEN))));
        }
    }

    @Test
    void aNoticeThatBlocksNothingStillOpensTheWarningsSectionByDefault() throws Exception {
        var sub = newSub();
        esi.reset();
        esi.adjustedPrice(TRITANIUM.value(), "4");
        esi.adjustedPrice(COMPONENT.value(), "100");
        adjusted.refresh();
        var id = quotable(sub);

        page(sub, id).andExpect(content().string(tagOf("warnings", OPEN)))
                .andExpect(content().string(not(tagOf("warnings", "data-keep-open"))));
    }

    @Test
    void everySectionHeaderHasAnIndicatorThatTurnsWhenItIsOpen() throws Exception {
        var sub = newSub();
        // a project with warnings, so that all six sections are there
        var id = started(sub);

        var html = page(sub, id).andReturn().getResponse().getContentAsString();
        // one shared triangle for each of the six sections: the header is a flex box, which leaves the browser's own triangle out
        assertThat(html.split("class=\"chevron\"", -1).length - 1).isEqualTo(6);
    }

    @Test
    void aWarningThatBlocksTheQuoteMakesItsSectionOpenWhateverTheUserKept() throws Exception {
        var sub = newSub();
        var id = started(sub);

        // no facility is chosen, so the costing warns and cannot be quoted
        page(sub, id).andExpect(content().string(tagOf("warnings", "data-keep-open")))
                .andExpect(content().string(containsString("Blocks the quote")));
    }

    @Test
    void aNoticeThatBlocksNothingLeavesItsSectionToTheUser() throws Exception {
        var sub = newSub();
        esi.reset();
        esi.adjustedPrice(TRITANIUM.value(), "4");
        esi.adjustedPrice(COMPONENT.value(), "100");
        adjusted.refresh();
        var id = quotable(sub);

        page(sub, id).andExpect(content().string(containsString("id=\"warnings\"")))
                .andExpect(content().string(not(tagOf("warnings", "data-keep-open"))))
                .andExpect(content().string(not(containsString("Blocks the quote"))));
    }

    /** An item nothing was chosen for is costed at the defaults, which is not the same as values typed in. */
    @Test
    void aBlueprintNobodyChoseIsLabelledDefaultAndTypedOnceItIsSaved() throws Exception {
        var sub = newSub();
        var id = quotable(sub);
        var row = java.util.regex.Pattern.compile("(?s)id=\"item-" + HAULER.value() + "\".*?</tr>");

        var before = row.matcher(page(sub, id).andReturn().getResponse().getContentAsString());
        assertThat(before.find()).isTrue();
        assertThat(before.group()).contains(">Default<").doesNotContain(">Typed<");

        mvc.perform(post("/projects/" + id + "/items/" + HAULER.value()).param("expectedVersion", String.valueOf(versionOf(id)))
                .param("me", "9").param("te", "18").with(signedIn(sub)).with(csrf())).andExpect(status().is3xxRedirection());

        var after = row.matcher(page(sub, id).andReturn().getResponse().getContentAsString());
        assertThat(after.find()).isTrue();
        assertThat(after.group()).contains(">Typed<").doesNotContain(">Default<");
    }

    @Test
    void aSaveReturnsToThePartOfThePageItWasMadeIn() throws Exception {
        var sub = newSub();
        var id = quotable(sub);
        var version = String.valueOf(versionOf(id));

        mvc.perform(post("/projects/" + id + "/config").param("expectedVersion", version).param("contractFee", "20000")
                        .param("anchor", "settings").with(signedIn(sub)).with(csrf()))
                .andExpect(redirectedUrl("/projects/" + id + "#settings"));
        mvc.perform(post("/projects/" + id + "/items/" + HAULER.value()).param("expectedVersion", String.valueOf(versionOf(id)))
                        .param("me", "9").param("te", "18").param("anchor", "item-" + HAULER.value()).with(signedIn(sub)).with(csrf()))
                .andExpect(redirectedUrl("/projects/" + id + "#item-" + HAULER.value()));
        mvc.perform(post("/projects/" + id + "/cost").param("anchor", "delivered-cost").with(signedIn(sub)).with(csrf()))
                .andExpect(redirectedUrl("/projects/" + id + "#delivered-cost"));
        mvc.perform(post("/projects/" + id + "/cost").with(signedIn(sub)).with(csrf()))
                .andExpect(redirectedUrl("/projects/" + id));
    }

    @Test
    void anAnchorThatIsNotAnIdTheWayThePageWritesThemIsLeftOut() throws Exception {
        var sub = newSub();
        var id = quotable(sub);

        for (var anchor : List.of("a b", "x?y=1", "//example.com", "1abc", "a#b", "a".repeat(41))) {
            mvc.perform(post("/projects/" + id + "/cost").param("anchor", anchor).with(signedIn(sub)).with(csrf()))
                    .andExpect(redirectedUrl("/projects/" + id));
        }
    }

    // ---- the text and the CSV of an issued quote ----

    /** Issues the quote of a costed, quotable project the way the quote card does. */
    private void issued(String sub, UUID id, String buyer, String note) throws Exception {
        mvc.perform(post("/projects/" + id + "/quotes").param("expectedVersion", String.valueOf(versionOf(id)))
                .param("buyer", buyer).param("note", note).param("expires", LocalDate.now().plusDays(7).toString())
                .with(signedIn(sub)).with(csrf())).andExpect(redirectedUrl("/projects/" + id));
    }

    @Test
    void anIssuedQuoteOffersItsTextToCopyAndItsCsvAndShowsNothingOfWhatItCost() throws Exception {
        var sub = newSub();
        var id = quotable(sub);
        page(sub, id).andExpect(content().string(not(containsString("id=\"quote-text-1\""))));

        issued(sub, id, "Kestrel <b>Dawn</b>", "By contract");

        var html = page(sub, id).andExpect(content().string(containsString("id=\"copy-quote-1\"")))
                .andExpect(content().string(containsString("href=\"/projects/" + id + "/quotes/1/csv\"")))
                // the buyer's name is text, so it is escaped in the box
                .andExpect(content().string(containsString("Quote 1 for Kestrel &lt;b&gt;Dawn&lt;/b&gt;")))
                .andExpect(content().string(not(containsString("<b>Dawn</b>"))))
                .andReturn().getResponse().getContentAsString();
        var box = html.substring(html.indexOf("id=\"quote-text-1\""), html.indexOf("</textarea>", html.indexOf("id=\"quote-text-1\"")));
        assertThat(box).contains("Total: ").contains(" ISK").contains("By contract").contains("Valid until ").contains(" \u00d7 ").contains(" = ");
        // the project has no Jita price for the Hauler, so the lines are priced alike, and the page says so
        assertThat(html).contains("priced alike");
        assertThat(box).doesNotContainIgnoringCase("margin").doesNotContainIgnoringCase("profit").doesNotContainIgnoringCase("cost");
    }

    @Test
    void theCsvIsADownloadWithTheProductsAndTheTotalAndAFormulaInTheBuyersNameIsMadeSafe() throws Exception {
        var sub = newSub();
        var id = quotable(sub);
        issued(sub, id, "=HYPERLINK(\"http://example.com\")", "a, b");

        var response = mvc.perform(get("/projects/" + id + "/quotes/1/csv").with(signedIn(sub)))
                .andExpect(status().isOk()).andReturn().getResponse();

        assertThat(response.getContentType()).startsWith("text/csv");
        assertThat(response.getHeader("Content-Disposition")).startsWith("attachment; filename=\"quote-").endsWith("-1.csv\"");
        var body = response.getContentAsString(java.nio.charset.StandardCharsets.UTF_8);
        assertThat(body).startsWith("Quote,Buyer,Valid until,Note\r\n")
                .contains("Item,Quantity,Price (ISK),Extension (ISK)\r\n")
                .contains("\r\nTotal,,,")
                // a quote in front of the formula, and the comma of the note makes it a quoted field
                .contains("\"'=HYPERLINK(\"\"http://example.com\"\")\"").contains("\"a, b\"");
        assertThat(body).doesNotContainIgnoringCase("margin").doesNotContainIgnoringCase("profit");
    }

    @Test
    void aCsvForAQuoteThatDoesNotExistOrBelongsToAnotherAccountIsNotFound() throws Exception {
        var owner = newSub();
        var id = quotable(owner);
        issued(owner, id, "Buyer", "");

        mvc.perform(get("/projects/" + id + "/quotes/2/csv").with(signedIn(owner))).andExpect(status().isNotFound());
        mvc.perform(get("/projects/" + id + "/quotes/1/csv").with(signedIn(newSub()))).andExpect(status().isNotFound());
        mvc.perform(get("/projects/" + UUID.randomUUID() + "/quotes/1/csv").with(signedIn(owner))).andExpect(status().isNotFound());
    }

    // ---- checking a costing against the game's window ----

    @Test
    void theComparePageLaysTheCostingOutLikeTheGamesWindowInBothLayouts() throws Exception {
        var sub = newSub();
        var id = quotable(sub);

        rendered(mvc.perform(get("/projects/" + id + "/compare").with(signedIn(sub)))).andExpect(status().isOk())
                .andExpect(content().string(containsString("id=\"source\"")))
                .andExpect(content().string(containsString("Draft costing made")))
                .andExpect(content().string(not(containsString("id=\"out-of-date\""))))
                // layout A: the window and its two hovers, with the names of what the job uses
                .andExpect(content().string(containsString("Required materials")))
                .andExpect(content().string(containsString("Tritanium")))
                .andExpect(content().string(containsString("Job duration modifiers")))
                .andExpect(content().string(containsString("Estimated Items value (EIV)")))
                .andExpect(content().string(containsString("Total job cost")))
                // layout B: a row for each line with an input for what the game shows
                .andExpect(content().string(containsString("data-game")))
                .andExpect(content().string(containsString("data-kind=\"dur\"")))
                .andExpect(content().string(containsString("id=\"view-a\"")))
                .andExpect(content().string(containsString("id=\"view-b\"")))
                .andExpect(content().string(containsString("/js/compare.js")));
    }

    @Test
    void theComparePageSaysWhenTheProjectWasChangedAfterTheCostingAndWhenThereIsNoCosting() throws Exception {
        var sub = newSub();
        var id = quotable(sub);
        mvc.perform(post("/projects/" + id + "/config").param("expectedVersion", String.valueOf(versionOf(id)))
                .param("marginPercent", "25").with(signedIn(sub)).with(csrf()));

        rendered(mvc.perform(get("/projects/" + id + "/compare").with(signedIn(sub))))
                .andExpect(content().string(containsString("id=\"out-of-date\"")));

        var empty = planEditing.create(viewerFor(sub), new CreatePlanCommand("Empty"));
        var location = mvc.perform(post("/projects").param("plan", empty.value().toString()).with(signedIn(sub)).with(csrf()))
                .andReturn().getResponse().getRedirectedUrl();
        rendered(mvc.perform(get(location + "/compare").with(signedIn(sub)))).andExpect(content().string(containsString("id=\"not-costed\"")))
                .andExpect(content().string(not(containsString("data-game"))));
    }

    @Test
    void anIssuedQuoteCanBeComparedAndItsCostingIsTheFrozenOne() throws Exception {
        var sub = newSub();
        var id = quotable(sub);
        issued(sub, id, "Buyer", "");

        // a quoted project shows its latest quote by itself, and any quote can be asked for
        rendered(mvc.perform(get("/projects/" + id + "/compare").with(signedIn(sub)))).andExpect(content().string(containsString("Quote 1, frozen")))
                .andExpect(content().string(not(containsString("id=\"out-of-date\""))));
        rendered(mvc.perform(get("/projects/" + id + "/compare").param("quote", "1").with(signedIn(sub))))
                .andExpect(content().string(containsString("Quote 1, frozen")));
        mvc.perform(get("/projects/" + id + "/compare").param("quote", "2").with(signedIn(sub))).andExpect(status().isNotFound());
        // the project page leads to it, from the costing and from the quote
        page(sub, id).andExpect(content().string(containsString("id=\"compare-quote-1\"")))
                .andExpect(content().string(containsString("href=\"/projects/" + id + "/compare?quote=1\"")));
    }

    @Test
    void theProjectPageLeadsToTheComparisonAndAnotherAccountsProjectIsNotFound() throws Exception {
        var owner = newSub();
        var id = quotable(owner);

        page(owner, id).andExpect(content().string(containsString("id=\"compare-link\"")))
                .andExpect(content().string(containsString("href=\"/projects/" + id + "/compare\"")));
        mvc.perform(get("/projects/" + id + "/compare").with(signedIn(newSub()))).andExpect(status().isNotFound());
        mvc.perform(get("/projects/" + UUID.randomUUID() + "/compare").with(signedIn(owner))).andExpect(status().isNotFound());
    }

    @Test
    void theNamesOfTheItemsAreEscapedOnTheComparePage() throws Exception {
        var sub = newSub();
        var viewer = viewerFor(sub);
        var plan = planEditing.create(viewer, new CreatePlanCommand("Escaping"));
        planEntry.addProduct(viewer, new AddProductCommand(plan, SECOND_SHIP, 1));
        var location = mvc.perform(post("/projects").param("plan", plan.value().toString()).with(signedIn(sub)).with(csrf()))
                .andReturn().getResponse().getRedirectedUrl();

        rendered(mvc.perform(get(location + "/compare").with(signedIn(sub))))
                .andExpect(content().string(containsString("Second &lt;b&gt;Ship&lt;/b&gt;")))
                .andExpect(content().string(not(containsString("<b>Ship</b>"))));
    }

    // ---- the Jita split as a price basis ----

    @Test
    void theJitaSplitIsAChoiceOfThePriceBasisAndIsSavedAndNamedInTheQuoteCard() throws Exception {
        var sub = newSub();
        var id = quotable(sub);
        page(sub, id).andExpect(content().string(containsString("<option value=\"SPLIT\"")))
                .andExpect(content().string(containsString("Jita split")))
                .andExpect(content().string(containsString("The midpoint of the best buy and the best sell price")))
                .andExpect(content().string(containsString("Against Jita sell, %")));

        mvc.perform(post("/projects/" + id + "/config").param("expectedVersion", String.valueOf(versionOf(id))).param("priceSide", "SPLIT")
                .with(signedIn(sub)).with(csrf())).andExpect(redirectedUrl("/projects/" + id));

        page(sub, id).andExpect(content().string(org.hamcrest.Matchers.matchesPattern("(?s).*<option value=\"SPLIT\"[^>]*selected=\"selected\".*")))
                .andExpect(content().string(containsString("Against Jita split, %")))
                // a changed basis is a change of an input, so the costing is out of date until it is costed again
                .andExpect(content().string(containsString("id=\"banner-stale\"")));
        assertThat(jdbc.sql("SELECT price_side FROM project WHERE public_id = :id").param("id", id).query(String.class).single()).isEqualTo("split");
    }

    @Test
    void aPriceBasisThatIsNotOneOfTheThreeIsRefusedAndSavesNothing() throws Exception {
        var sub = newSub();
        var id = quotable(sub);
        var before = versionOf(id);

        mvc.perform(post("/projects/" + id + "/config").param("expectedVersion", String.valueOf(before)).param("priceSide", "MIDDLE")
                .with(signedIn(sub)).with(csrf())).andExpect(flash().attribute("error", "invalid"));

        assertThat(versionOf(id)).isEqualTo(before);
    }

    // ---- typing a price for an item the market has none for ----

    /** A costed market-referenced project of one Hauler, which has no Jita price in the scenario, so it cannot be quoted. */
    private UUID marketQuoteWithoutAHaulerPrice(String sub) throws Exception {
        var id = quotable(sub);
        mvc.perform(post("/projects/" + id + "/config").param("expectedVersion", String.valueOf(versionOf(id))).param("mode", "MARKET")
                .with(signedIn(sub)).with(csrf()));
        mvc.perform(post("/projects/" + id + "/cost").with(signedIn(sub)).with(csrf()));
        return id;
    }

    private ResultActions typed(String sub, UUID id, String price) throws Exception {
        return mvc.perform(post("/projects/" + id + "/prices/" + HAULER.value()).param("expectedVersion", String.valueOf(versionOf(id)))
                .param("price", price).param("anchor", "warnings").with(signedIn(sub)).with(csrf()));
    }

    @Test
    void aProductWithNoPriceNamesItselfAndTypingOneMakesTheMarketQuote() throws Exception {
        var sub = newSub();
        var id = marketQuoteWithoutAHaulerPrice(sub);
        page(sub, id).andExpect(content().string(containsString("Test Hauler has no Jita price, so a market-referenced quote cannot be made.")))
                .andExpect(content().string(containsString("id=\"save-price-" + HAULER.value() + "-no_market_price\"")))
                .andExpect(content().string(containsString("id=\"cannot-issue\"")))
                .andExpect(content().string(not(containsString("id=\"quote-price\""))))
                .andExpect(content().string(not(containsString("id=\"typed-prices\""))));

        typed(sub, id, "1,250,000").andExpect(redirectedUrl("/projects/" + id + "#warnings"));

        // the price is typed, the costing is out of date, and the warning says to cost it again instead of offering the box twice
        page(sub, id).andExpect(content().string(containsString("Typed: 1,250,000.00 ISK per unit. Press Cost it again.")))
                .andExpect(content().string(not(containsString("id=\"save-price-" + HAULER.value()))))
                .andExpect(content().string(containsString("id=\"typed-prices\"")))
                .andExpect(content().string(containsString("id=\"typed-price-" + HAULER.value() + "\"")))
                .andExpect(content().string(containsString("id=\"banner-stale\"")));

        mvc.perform(post("/projects/" + id + "/cost").with(signedIn(sub)).with(csrf()));

        // 1 Hauler at the typed 1,250,000, with no premium, rounded up to the quote step
        page(sub, id).andExpect(content().string(not(containsString("has no Jita price"))))
                .andExpect(content().string(containsString("id=\"quote-price\"")))
                .andExpect(content().string(containsString("1,250,000.00 ISK")))
                .andExpect(content().string(not(containsString("id=\"cannot-issue\""))));
        assertThat(jdbc.sql("""
                SELECT p.source FROM project_price p JOIN project j ON j.id = p.project_id WHERE j.public_id = :id AND p.type_id = :type
                """).param("id", id).param("type", HAULER.value()).query(String.class).single()).isEqualTo("manual");
    }

    @Test
    void aPriceThatIsNotANumberAsTheGameWritesItIsRefusedWithAMessageAndSavesNothing() throws Exception {
        var sub = newSub();
        var id = marketQuoteWithoutAHaulerPrice(sub);
        var before = versionOf(id);

        // a comma used as a decimal point (7,5) would be read as 75 if commas were just dropped
        for (var bad : List.of("7,5", "abc", "-5", "0", "1,25,000", "", "1e6", "5.")) {
            typed(sub, id, bad).andExpect(redirectedUrl("/projects/" + id)).andExpect(flash().attribute("error", "price"));
        }

        assertThat(versionOf(id)).isEqualTo(before);
        page(sub, id).andExpect(content().string(not(containsString("id=\"typed-prices\""))));
    }

    @Test
    void theMarketPriceCanBeTakenBack() throws Exception {
        var sub = newSub();
        var id = marketQuoteWithoutAHaulerPrice(sub);
        typed(sub, id, "7500.50");
        esi.sell(HAULER.value(), "9000.00");

        mvc.perform(post("/projects/" + id + "/prices/" + HAULER.value() + "/market").param("expectedVersion", String.valueOf(versionOf(id)))
                        .param("anchor", "typed-prices").with(signedIn(sub)).with(csrf()))
                .andExpect(redirectedUrl("/projects/" + id + "#typed-prices"));

        page(sub, id).andExpect(content().string(not(containsString("id=\"typed-prices\""))));
        assertThat(jdbc.sql("""
                SELECT p.source, p.sell FROM project_price p JOIN project j ON j.id = p.project_id WHERE j.public_id = :id AND p.type_id = :type
                """).param("id", id).param("type", HAULER.value()).query((rs, n) -> rs.getString(1) + " " + rs.getBigDecimal(2).toPlainString())
                .single()).isEqualTo("market 9000.00");
    }

    @Test
    void aQuotedProjectShowsItsTypedPricesWithoutButtonsAndRefusesAPriceAndAnotherAccountsProjectIsNotFound() throws Exception {
        var sub = newSub();
        var id = marketQuoteWithoutAHaulerPrice(sub);
        typed(sub, id, "9000");
        mvc.perform(post("/projects/" + id + "/cost").with(signedIn(sub)).with(csrf()));
        mvc.perform(post("/projects/" + id + "/quotes").param("expectedVersion", String.valueOf(versionOf(id))).with(signedIn(sub)).with(csrf()))
                .andExpect(redirectedUrl("/projects/" + id));

        page(sub, id).andExpect(content().string(containsString("id=\"typed-prices\"")))
                .andExpect(content().string(not(containsString("id=\"use-market-"))));
        typed(sub, id, "10").andExpect(flash().attribute("error", "locked"));
        mvc.perform(post("/projects/" + id + "/prices/" + HAULER.value()).param("expectedVersion", "1").param("price", "5")
                .with(signedIn(newSub())).with(csrf())).andExpect(status().isNotFound());
        mvc.perform(post("/projects/" + id + "/prices/" + HAULER.value() + "/market").param("expectedVersion", "1")
                .with(signedIn(newSub())).with(csrf())).andExpect(status().isNotFound());
    }

    // ---- one list of skills for the project ----

    @Test
    void theSettingsListEachSkillTheItemsNeedOnceAndSaveItsLevelForTheProject() throws Exception {
        var sub = newSub();
        var id = quotable(sub);
        var nanite = 11442; // Nanite Engineering, which the Hauler's blueprint requires
        page(sub, id).andExpect(content().string(containsString("id=\"project-skills\"")))
                .andExpect(content().string(containsString("name=\"skill-" + nanite + "\"")));

        mvc.perform(post("/projects/" + id + "/config").param("expectedVersion", String.valueOf(versionOf(id)))
                        .param("skill-" + nanite, "4").param("skill-999999", "3").with(signedIn(sub)).with(csrf()))
                .andExpect(redirectedUrl("/projects/" + id));

        // a skill the page does not show is not taken from the form
        assertThat(skillRows(id)).containsExactly(nanite + " 4");
        page(sub, id).andExpect(content().string(containsString("id=\"banner-stale\"")));

        // saving something else keeps the level, and a level out of range is refused
        mvc.perform(post("/projects/" + id + "/config").param("expectedVersion", String.valueOf(versionOf(id)))
                .param("industry", "3").with(signedIn(sub)).with(csrf()));
        mvc.perform(post("/projects/" + id + "/config").param("expectedVersion", String.valueOf(versionOf(id)))
                        .param("skill-" + nanite, "6").with(signedIn(sub)).with(csrf()))
                .andExpect(flash().attribute("error", "invalid"));
        assertThat(skillRows(id)).containsExactly(nanite + " 4");
    }

    private List<String> skillRows(UUID id) {
        return jdbc.sql("SELECT s.skill_type_id, s.level FROM project_skill s JOIN project p ON p.id = s.project_id WHERE p.public_id = :id")
                .param("id", id).query((rs, n) -> rs.getInt(1) + " " + rs.getInt(2)).list();
    }

    @Test
    void theSettingsChooseHowRunsAreSplitAndTheLongestJob() throws Exception {
        var sub = newSub();
        var id = quotable(sub);
        page(sub, id).andExpect(content().string(containsString("name=\"splitStrategy\"")))
                .andExpect(content().string(containsString("name=\"maxJobDays\" value=\"\"")));

        mvc.perform(post("/projects/" + id + "/config").param("expectedVersion", String.valueOf(versionOf(id)))
                .param("splitStrategy", "COPIES_FIRST").param("maxJobDays", "1.5").with(signedIn(sub)).with(csrf()))
                .andExpect(redirectedUrl("/projects/" + id));
        // a change of something else keeps them, as the quote card's form does not send them
        mvc.perform(post("/projects/" + id + "/config").param("expectedVersion", String.valueOf(versionOf(id)))
                .param("marginPercent", "10").with(signedIn(sub)).with(csrf()));

        assertThat(jdbc.sql("SELECT split_strategy || ' ' || max_job_seconds FROM project WHERE public_id = :id").param("id", id)
                .query(String.class).single()).isEqualTo("copies_first 129600");
        page(sub, id).andExpect(content().string(containsString("name=\"maxJobDays\" value=\"1.5\"")))
                .andExpect(content().string(containsString("id=\"banner-stale\"")));
    }

    @Test
    void savingSettingsWithAFacilityDeletedElsewhereIsAMessageOnThePage() throws Exception {
        var sub = newSub();
        var id = started(sub);
        var gone = azbel(sub);
        jdbc.sql("DELETE FROM facility WHERE public_id = :id").param("id", gone).update();
        var before = versionOf(id);

        mvc.perform(post("/projects/" + id + "/config").param("expectedVersion", String.valueOf(before))
                        .param("defaultFacility", gone.toString()).with(signedIn(sub)).with(csrf()))
                .andExpect(status().is3xxRedirection())
                .andExpect(flash().attribute("error", "facilityGone"));

        assertThat(versionOf(id)).isEqualTo(before);
    }

    @Test
    void aHugeFeeIsRefusedWithAMessage() throws Exception {
        var sub = newSub();
        var id = started(sub);
        var before = versionOf(id);

        for (var field : new String[] {"contractFee", "iskPerHour", "iskPerCubicMeter", "quoteStep", "premiumPercent"}) {
            mvc.perform(post("/projects/" + id + "/config").param("expectedVersion", String.valueOf(before))
                            .param(field, "1e19").with(signedIn(sub)).with(csrf()))
                    .andExpect(status().is3xxRedirection()).andExpect(flash().attributeExists("error"));
        }
        mvc.perform(post("/projects/" + id + "/items/" + HAULER.value()).param("expectedVersion", String.valueOf(before))
                        .param("me", "1").param("te", "2").param("facility", "").param("blueprintCostPerRun", "1e19")
                        .with(signedIn(sub)).with(csrf()))
                .andExpect(status().is3xxRedirection()).andExpect(flash().attributeExists("error"));

        assertThat(versionOf(id)).isEqualTo(before);
    }

    @Test
    void theLatestQuoteOfSeveralOffersTheTwoWaysToDeleteItAndOthersOffer0ne() throws Exception {
        var sub = newSub();
        var id = quotable(sub);
        for (int number = 1; number <= 2; number++) {
            if (number > 1) {
                mvc.perform(post("/projects/" + id + "/quotes/1/new-version").param("expectedVersion", String.valueOf(versionOf(id)))
                        .with(signedIn(sub)).with(csrf()));
                mvc.perform(post("/projects/" + id + "/cost").with(signedIn(sub)).with(csrf()));
            }
            mvc.perform(post("/projects/" + id + "/quotes").param("expectedVersion", String.valueOf(versionOf(id)))
                    .with(signedIn(sub)).with(csrf()));
        }

        var html = rendered(page(sub, id)).andReturn().getResponse().getContentAsString();

        assertThat(html).contains("id=\"delete-quote-draft-2\"", "id=\"delete-quote-previous-2\"", "Delete and go back to quote 1",
                "id=\"delete-quote-confirm-1\"").doesNotContain("id=\"delete-quote-confirm-2\"", "id=\"delete-quote-draft-1\"");

        mvc.perform(post("/projects/" + id + "/quotes/2/delete").with(signedIn(sub)).with(csrf()))
                .andExpect(flash().attribute("error", "quoteChoice"));
        mvc.perform(post("/projects/" + id + "/quotes/2/delete").param("then", "DRAFT").with(signedIn(sub)).with(csrf()))
                .andExpect(status().is3xxRedirection());
        assertThat(jdbc.sql("SELECT status FROM project WHERE public_id = :id").param("id", id).query(String.class).single())
                .isEqualTo("draft");
    }

    @Test
    void aProjectStoredAboveWhatMayBeEnteredStillOpensAndAPercentIsJudgedAsStored() throws Exception {
        var sub = newSub();
        var id = started(sub);
        jdbc.sql("UPDATE project SET contract_fee = 5e16, premium_percent = 999.5 WHERE public_id = :id").param("id", id).update();

        rendered(page(sub, id)).andExpect(status().isOk());

        jdbc.sql("UPDATE project SET contract_fee = 0, premium_percent = 0 WHERE public_id = :id").param("id", id).update();
        for (var field : new String[][] {{"premiumPercent", "-99.999999"}, {"marginPercent", "99.999999"}}) {
            mvc.perform(post("/projects/" + id + "/config").param("expectedVersion", String.valueOf(versionOf(id)))
                            .param(field[0], field[1]).with(signedIn(sub)).with(csrf()))
                    .andExpect(status().is3xxRedirection()).andExpect(flash().attributeExists("error"));
        }
    }

    @Test
    void theCardShowsWhatTheBuyerIsGivenBeforeAndAfterTheQuoteIsIssued() throws Exception {
        var sub = newSub();
        var id = quotable(sub);
        // many units, so that rounding each price up moves the total visibly
        mvc.perform(post("/projects/" + id + "/products/" + HAULER.value() + "/quantity").param("expectedVersion", String.valueOf(versionOf(id)))
                .param("quantity", "700001").with(signedIn(sub)).with(csrf())).andExpect(status().is3xxRedirection());
        mvc.perform(post("/projects/" + id + "/cost").with(signedIn(sub)).with(csrf()));
        var calculated = jdbc.sql("""
                SELECT (c.document -> 'quote' ->> 'price')::numeric FROM project_costing c JOIN project p ON p.id = c.project_id
                WHERE p.public_id = :id
                """).param("id", id).query(java.math.BigDecimal.class).single();

        var draft = rendered(page(sub, id)).andReturn().getResponse().getContentAsString();
        mvc.perform(post("/projects/" + id + "/quotes").param("expectedVersion", String.valueOf(versionOf(id)))
                .with(signedIn(sub)).with(csrf()));
        var quoted = rendered(page(sub, id)).andReturn().getResponse().getContentAsString();

        var issued = jdbc.sql("SELECT q.price FROM project_quote q JOIN project p ON p.id = q.project_id WHERE p.public_id = :id")
                .param("id", id).query(java.math.BigDecimal.class).single();
        assertThat(issued).isGreaterThan(calculated);
        var shown = new java.text.DecimalFormat("#,##0.00", java.text.DecimalFormatSymbols.getInstance(java.util.Locale.ROOT))
                .format(issued) + " ISK";
        for (var html : new String[] {draft, quoted}) {
            assertThat(between(html, "id=\"quote-price\"", "</p>")).contains(shown);
            assertThat(between(html, "id=\"header-quote\"", "</div>")).contains(shown);
        }
    }

    private static String between(String html, String from, String to) {
        var start = html.indexOf(from);
        return html.substring(start, html.indexOf(to, start));
    }
}
