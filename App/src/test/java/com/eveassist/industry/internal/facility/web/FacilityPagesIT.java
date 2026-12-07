package com.eveassist.industry.internal.facility.web;

import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.containsString;
import static org.hamcrest.Matchers.matchesPattern;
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
import com.eveassist.industry.internal.plan.application.AddProductCommand;
import com.eveassist.industry.internal.plan.application.CreatePlanCommand;
import com.eveassist.industry.internal.plan.application.PlanEditing;
import com.eveassist.industry.internal.plan.application.PlanEntry;
import java.math.BigDecimal;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;
import org.springframework.test.web.servlet.request.RequestPostProcessor;

/**
 * The Facilities list, a facility's own page and its parts drawn again, with each case they have to handle, because
 * Thymeleaf checks nothing when the code compiles. The SDE fixture's Azbel (35826) fits a Manufacturing Plant, a Research
 * Lab and the copy rig 43729; Dodenvale is high-sec, Tama low-sec and J100640 a wormhole.
 */
@AutoConfigureMockMvc
class FacilityPagesIT extends IntegrationTest {

    private static final String AZBEL = "35826";
    private static final String COPY_RIG = "43729";
    private static final String DODENVALE = "30003814";
    private static final String TAMA = "30002053";
    private static final String J100640 = "31002357";

    @Autowired
    MockMvc mvc;

    @Autowired
    PlanEditing planEditing;

    @Autowired
    PlanEntry planEntry;

    @Autowired
    JdbcClient jdbc;

    private RequestPostProcessor signedIn(String sub) {
        accounts.signedIn(sub, "Test Pilot");
        return oidcLogin().idToken(token -> token.subject(sub)).authorities(new SimpleGrantedAuthority("ROLE_USER"));
    }

    private static ResultActions rendered(ResultActions result) throws Exception {
        return result.andExpect(content().string(not(containsString("??"))));
    }

    private MockHttpServletRequestBuilder form(String sub, MockHttpServletRequestBuilder request, String... fields) {
        for (int i = 0; i < fields.length; i += 2) {
            request.param(fields[i], fields[i + 1]);
        }
        return request.with(signedIn(sub)).with(csrf());
    }

    private String page(String sub, String path) throws Exception {
        return rendered(mvc.perform(get(path).with(signedIn(sub)))).andExpect(status().isOk()).andReturn().getResponse().getContentAsString();
    }

    /** Adds an Azbel in Dodenvale that manufactures, the way the page does, and answers its id. */
    private UUID added(String sub, String name, String index) throws Exception {
        mvc.perform(form(sub, post("/facilities"), "name", name, "structure", AZBEL, "solarSystemId", DODENVALE,
                "service", "manufacturing_plant", "index-manufacturing", index))
                .andExpect(redirectedUrl("/facilities"));
        return idOf(name);
    }

    private UUID idOf(String name) {
        return jdbc.sql("SELECT public_id FROM facility WHERE name = :name ORDER BY id DESC LIMIT 1").param("name", name)
                .query(UUID.class).single();
    }

    private UUID projectUsing(String sub, UUID facility) throws Exception {
        var viewer = viewerFor(sub);
        var plan = planEditing.create(viewer, new CreatePlanCommand("Plan"));
        planEntry.addProduct(viewer, new AddProductCommand(plan, HAULER, 1));
        var location = mvc.perform(form(sub, post("/projects"), "plan", plan.value().toString())).andReturn().getResponse().getRedirectedUrl();
        var project = UUID.fromString(location.substring("/projects/".length()));
        var version = jdbc.sql("SELECT version FROM project WHERE public_id = :id").param("id", project).query(Long.class).single();
        mvc.perform(form(sub, post("/projects/" + project + "/config"), "expectedVersion", String.valueOf(version),
                "defaultFacility", facility.toString()));
        return project;
    }

    @Test
    void theListWithNoFacilitiesSaysSoAndLeadsToANewFacilitysPage() throws Exception {
        var list = page(newSub(), "/facilities");

        assertThat(list).contains("id=\"no-facilities\"").contains("href=\"/facilities/new\"").contains("id=\"nav-facilities\"");
    }

    @Test
    void aNewFacilitysPageHasEveryPartOfTheFormAndTheSdesStructures() throws Exception {
        var editor = page(newSub(), "/facilities/new");

        assertThat(editor).contains("id=\"facility-form\"").contains("action=\"/facilities\"")
                .contains("id=\"facility-place\"").contains("id=\"system-search\"").contains("id=\"facility-fitting\"")
                .contains("id=\"facility-summary\"").contains("name=\"tax-manufacturing_super_capitals\"")
                .contains("name=\"index-researching_material_efficiency\"").contains("<option value=\"35826\">Azbel</option>")
                // nothing is offered until a service is chosen
                .contains("not offered here").doesNotContain("hx-swap-oob");
    }

    @Test
    void anAddedFacilityIsListedWithItsStructureSystemServicesAndIndicesAgeAndItsNameEscaped() throws Exception {
        var sub = newSub();
        var id = added(sub, "Azbel <b>one</b>", "2.16");

        var list = page(sub, "/facilities");

        assertThat(list).contains("id=\"facility-" + id + "\"").contains("Azbel &lt;b&gt;one&lt;/b&gt;").doesNotContain("<b>one</b>")
                .contains("Dodenvale").contains(">Manufacturing<").contains("indices typed today")
                .contains("href=\"/facilities/" + id + "\"").doesNotContain("id=\"no-facilities\"");
        assertThat(page(sub, "/facilities/" + id)).contains("value=\"2.16\"").contains("id=\"bonuses-from-sde\"")
                .contains("action=\"/facilities/" + id + "\"").contains("typed today");
    }

    @Test
    void anEmptyFormIsAFacilityWithNoStructureNoIndexNoTaxAndTheSccSurchargeOfFour() throws Exception {
        var sub = newSub();
        mvc.perform(form(sub, post("/facilities"), "name", "Bare", "tax-manufacturing", "", "index-manufacturing", ""))
                .andExpect(redirectedUrl("/facilities"));

        var id = idOf("Bare");
        assertThat(jdbc.sql("SELECT scc_surcharge_percent FROM facility WHERE public_id = :id").param("id", id).query(BigDecimal.class).single())
                .isEqualByComparingTo("4");
        assertThat(jdbc.sql("SELECT count(*) FROM facility_index i JOIN facility f ON f.id = i.facility_id WHERE f.public_id = :id")
                .param("id", id).query(Long.class).single()).isZero();
        assertThat(jdbc.sql("SELECT count(*) FROM facility_tax t JOIN facility f ON f.id = t.facility_id WHERE f.public_id = :id")
                .param("id", id).query(Long.class).single()).isZero();
        assertThat(page(sub, "/facilities")).contains("no index typed").contains("place not said").contains("no services");
    }

    @Test
    void aFacilityAddedForAProjectReturnsToThatProjectsSettings() throws Exception {
        var sub = newSub();
        var project = UUID.randomUUID();

        mvc.perform(form(sub, post("/facilities"), "name", "Quick", "project", project.toString()))
                .andExpect(redirectedUrl("/projects/" + project + "#settings"));
        // anything that is not a project id is ignored, so the redirect cannot be pointed anywhere else
        for (var notAnId : new String[] {"//example.com", "x y", "../admin", "1"}) {
            mvc.perform(form(sub, post("/facilities"), "name", "Other " + notAnId.length(), "project", notAnId))
                    .andExpect(redirectedUrl("/facilities"));
        }
    }

    @Test
    void theProjectTheUserCameFromIsKeptOnEveryPageAndThroughEveryForm() throws Exception {
        var sub = newSub();
        var facility = added(sub, "Mine", "2");
        var project = UUID.randomUUID();

        assertThat(page(sub, "/facilities?project=" + project)).contains("id=\"back-to-project\"")
                .contains("href=\"/projects/" + project + "\"").contains("href=\"/facilities/new?project=" + project + "\"")
                .contains("href=\"/facilities/" + facility + "?project=" + project + "\"")
                .contains("name=\"project\" value=\"" + project + "\"");
        assertThat(page(sub, "/facilities/" + facility + "?project=" + project))
                .contains("name=\"project\" value=\"" + project + "\"").contains("href=\"/facilities?project=" + project + "\"");
        assertThat(page(sub, "/facilities/new?from=defaults")).contains("name=\"from\" value=\"defaults\"")
                .contains("href=\"/facilities?from=defaults\"");
        // opened from the menu there is no project, and a value that is not an id is ignored
        assertThat(page(sub, "/facilities")).doesNotContain("id=\"back-to-project\"");
        assertThat(page(sub, "/facilities?project=//example.com")).doesNotContain("id=\"back-to-project\"");

        // changing or deleting returns to the list and keeps the project
        mvc.perform(form(sub, post("/facilities/" + facility), "name", "Mine", "project", project.toString()))
                .andExpect(redirectedUrl("/facilities?project=" + project));
        mvc.perform(form(sub, post("/facilities/" + facility + "/delete"), "project", project.toString()))
                .andExpect(redirectedUrl("/facilities?project=" + project));
    }

    @Test
    void aChangedFacilityShowsItsNewValuesOnItsPage() throws Exception {
        var sub = newSub();
        var id = added(sub, "Azbel", "2.16");

        mvc.perform(form(sub, post("/facilities/" + id), "name", "Renamed", "structure", "", "index-manufacturing", "3.5",
                "index-invention", "1.945", "tax-manufacturing", "1.5", "securityBand", "low")).andExpect(redirectedUrl("/facilities"));

        assertThat(page(sub, "/facilities/" + id)).contains("Renamed").contains("value=\"3.5\"").contains("value=\"1.945\"")
                .contains("value=\"1.5\"").containsPattern("<option value=\"low\"[^>]*selected");
        assertThat(page(sub, "/facilities")).contains("Low-sec");
    }

    @Test
    void aFacilityUsedByADraftSaysSoAndDeletingItTellsHowManyWereChanged() throws Exception {
        var sub = newSub();
        var id = added(sub, "Shared", "2");
        projectUsing(sub, id);

        assertThat(page(sub, "/facilities")).contains("Used by 1 drafts").contains("1 draft projects use it");

        mvc.perform(form(sub, post("/facilities/" + id + "/delete")))
                .andExpect(redirectedUrl("/facilities")).andExpect(flash().attribute("deletedDrafts", 1));
        assertThat(page(sub, "/facilities")).contains("id=\"no-facilities\"");
    }

    @Test
    void anotherAccountsFacilityIsNotFoundToSeeChangeOrDelete() throws Exception {
        var owner = newSub();
        var id = added(owner, "Mine", "2");
        var stranger = newSub();

        mvc.perform(get("/facilities/" + id).with(signedIn(stranger))).andExpect(status().isNotFound());
        mvc.perform(form(stranger, post("/facilities/" + id), "name", "Taken")).andExpect(status().isNotFound());
        mvc.perform(form(stranger, post("/facilities/" + id + "/delete"))).andExpect(status().isNotFound());
        mvc.perform(form(owner, post("/facilities/" + UUID.randomUUID() + "/delete"))).andExpect(status().isNotFound());
        assertThat(page(stranger, "/facilities")).contains("id=\"no-facilities\"");
        assertThat(page(owner, "/facilities")).contains("Mine");
    }

    @Test
    void aRefusedFormComesBackWithWhatWasTypedAndSavesNothing() throws Exception {
        var sub = newSub();
        var id = added(sub, "Keep", "2");

        rendered(mvc.perform(form(sub, post("/facilities"), "name", "   ", "index-copying", "3.7285")))
                .andExpect(status().isUnprocessableContent())
                .andExpect(content().string(containsString("name is 1 to 100 characters.")))
                .andExpect(content().string(containsString("value=\"3.7285\"")));
        mvc.perform(form(sub, post("/facilities"), "name", "x".repeat(101))).andExpect(status().isUnprocessableContent());
        for (var refused : new String[][] {{"structure", AZBEL, "tax-research", "101"}, {"index-manufacturing", "abc"},
                {"structure", "Azbel"},
                // a rig needs a system or a band, and the structure must fit it there; an Upwell structure has no Factory
                {"structure", AZBEL, "rig", COPY_RIG}, {"structure", AZBEL, "service", "npc_factory"}}) {
            var fields = new String[refused.length + 2];
            fields[0] = "name";
            fields[1] = "Refused";
            System.arraycopy(refused, 0, fields, 2, refused.length);
            rendered(mvc.perform(form(sub, post("/facilities"), fields)))
                    .andExpect(status().isUnprocessableContent())
                    .andExpect(content().string(containsString("A value was refused, and nothing was saved.")));
        }
        rendered(mvc.perform(form(sub, post("/facilities/" + id), "name", "Keep", "structureTimePercent", "-1")))
                .andExpect(status().isUnprocessableContent())
                .andExpect(content().string(containsString("action=\"/facilities/" + id + "\"")));

        // the tests of a run share one database, so only this account's facilities are counted
        assertThat(jdbc.sql("SELECT count(*) FROM facility WHERE owner_account_id = :owner")
                .param("owner", viewerFor(sub).accountId().value()).query(Long.class).single()).isEqualTo(1L);
        assertThat(page(sub, "/facilities/" + id)).contains("value=\"2\"");
    }

    @Test
    void aSystemIsFoundByTypingPartOfItsName() throws Exception {
        var sub = newSub();

        assertThat(page(sub, "/facilities/systems?systemSearch=dode")).contains("data-pick-system=\"30003814\"").contains("Dodenvale")
                .contains("High-sec");
        assertThat(page(sub, "/facilities/systems?systemSearch=J1006")).contains("Null-sec or wormhole");
        assertThat(page(sub, "/facilities/systems?systemSearch=nowhere")).contains("No system has that name.");
        assertThat(page(sub, "/facilities/systems?systemSearch=")).doesNotContain("data-pick-system").doesNotContain("No system has");
    }

    @Test
    void choosingAStructureDrawsWhatItCanFitAndTheSummaryOutOfBand() throws Exception {
        var sub = newSub();

        var drawn = rendered(mvc.perform(form(sub, post("/facilities/redraw"), "parts", "fitting,summary", "structure", AZBEL,
                "securityBand", "high")))
                .andExpect(status().isOk()).andReturn().getResponse().getContentAsString();

        assertThat(drawn).contains("id=\"facility-fitting\"").contains("id=\"facility-summary\"").doesNotContain("id=\"facility-place\"")
                .containsPattern("id=\"facility-fitting\"[^>]*hx-swap-oob=\"true\"").contains("Standup Manufacturing Plant I")
                .contains("<option value=\"43729\">Standup L-Set Blueprint Copy Optimization I</option>")
                .contains("The Azbel&#39;s own bonuses");
        // an NPC station offers a Factory and a Laboratory and has no rigs
        var station = rendered(mvc.perform(form(sub, post("/facilities/redraw"), "parts", "fitting", "structure", "npc_station")))
                .andReturn().getResponse().getContentAsString();
        assertThat(station).contains("value=\"npc_factory\"").contains("value=\"npc_laboratory\"").contains("An NPC station has no rigs.")
                .doesNotContain("Standup Manufacturing Plant I");
    }

    @Test
    void theSummaryScalesARigBySecurityAndSaysWhatIsNotOfferedOrHasNoIndex() throws Exception {
        var sub = newSub();
        String[] azbel = {"parts", "summary", "structure", AZBEL, "service", "research_lab", "rig", COPY_RIG, "index-copying", "3.7285"};

        var highSec = summary(sub, azbel, "solarSystemId", DODENVALE);
        var lowSec = summary(sub, azbel, "solarSystemId", TAMA);

        // the copy rig's time and job fee bonuses, ×1 in high-sec and ×1.9 in low-sec
        assertThat(highSec).containsPattern("(?s)id=\"summary-copying\".*?3.7285%.*?Blueprint Copy Optimization I.*?time −20%.*?job fee −10%");
        assertThat(lowSec).containsPattern("(?s)id=\"summary-copying\".*?Copy Optimization I.*?time −38%.*?job fee −19%");
        // ME research is run by the Research Lab, but has no index typed; manufacturing has no service
        assertThat(highSec).containsPattern("(?s)id=\"summary-researching_material_efficiency\".*?not typed")
                .containsPattern("(?s)id=\"summary-manufacturing\".*?not offered here");
        // a value that is not one: nothing is worked out, and the page says so
        assertThat(summary(sub, new String[] {"parts", "summary", "index-copying", "abc"})).contains("id=\"summary-refused\"");
    }

    private String summary(String sub, String[] fields, String... more) throws Exception {
        var all = new String[fields.length + more.length];
        System.arraycopy(fields, 0, all, 0, fields.length);
        System.arraycopy(more, 0, all, fields.length, more.length);
        return rendered(mvc.perform(form(sub, post("/facilities/redraw"), all))).andExpect(status().isOk())
                .andReturn().getResponse().getContentAsString();
    }

    @Test
    void choosingASystemBringsItsIndicesAndSaysWhoElseSharesThem() throws Exception {
        var sub = newSub();
        mvc.perform(form(sub, post("/facilities"), "name", "Remy Martin", "structure", AZBEL, "solarSystemId", J100640,
                "index-manufacturing", "0.13895")).andExpect(redirectedUrl("/facilities"));

        // a new facility chosen to be there: the system's index replaces the one typed, an index the system has none of stays
        var place = rendered(mvc.perform(form(sub, post("/facilities/redraw"), "parts", "place,fitting,summary",
                "solarSystemId", J100640, "index-manufacturing", "9", "index-copying", "1.5", "securityBand", "low")))
                .andReturn().getResponse().getContentAsString();
        assertThat(place).containsPattern("name=\"index-manufacturing\"[^>]*value=\"0.13895\"")
                .containsPattern("name=\"index-copying\"[^>]*value=\"1.5\"").contains("id=\"facility-system\"").contains("J100640")
                .contains("Shared with 1 other facilities in J100640").doesNotContain("id=\"system-search\"");
        // the facility itself is not counted among the others
        var own = idOf("Remy Martin");
        assertThat(page(sub, "/facilities/" + own)).contains("Kept for J100640").doesNotContain("id=\"indices-shared\"");
        // with no system, the search and the band are back
        var nowhere = rendered(mvc.perform(form(sub, post("/facilities/redraw"), "parts", "place", "solarSystemId", "")))
                .andReturn().getResponse().getContentAsString();
        assertThat(nowhere).contains("id=\"system-search\"").contains("id=\"facility-band\"");
    }

    @Test
    void aFacilityKeptTypedSaysSoAndOffersTheStructuresOwnBonuses() throws Exception {
        var sub = newSub();
        var id = added(sub, "Kept", "2");
        jdbc.sql("UPDATE facility SET structure_bonuses_typed = true, structure_time_percent = 25 WHERE public_id = :id").param("id", id).update();

        var editor = page(sub, "/facilities/" + id);

        assertThat(editor).contains("name=\"structureBonusesTyped\" value=\"true\" checked").contains("Keep the typed bonuses instead of the Azbel&#39;s own")
                .containsPattern("name=\"structureTimePercent\" value=\"25\"").doesNotContain("id=\"bonuses-from-sde\"");
        // saved without it, the structure's own count
        mvc.perform(form(sub, post("/facilities/" + id), "name", "Kept", "structure", AZBEL, "solarSystemId", DODENVALE,
                "service", "manufacturing_plant", "index-manufacturing", "2")).andExpect(redirectedUrl("/facilities"));
        assertThat(page(sub, "/facilities/" + id)).contains("id=\"bonuses-from-sde\"");
    }

    @Test
    void theProjectPageHasNoFacilitiesSectionAndLeadsToTheFacilitiesPageFromItsDropdown() throws Exception {
        var sub = newSub();
        var id = added(sub, "Dodenvale Azbel", "2.16");
        var project = projectUsing(sub, id);

        rendered(mvc.perform(get("/projects/" + project).with(signedIn(sub))))
                .andExpect(content().string(not(containsString("data-section=\"facilities\""))))
                .andExpect(content().string(containsString("Dodenvale Azbel")))
                .andExpect(content().string(containsString("value=\"__new\"")))
                .andExpect(content().string(containsString("data-goto=\"/facilities?project=" + project + "\"")))
                // the dropdown reads: None, the facilities, and last the entry that leads to the Facilities page
                .andExpect(content().string(matchesPattern(
                        "(?s).*<select id=\"default-facility\".*?value=\"\".*?Dodenvale Azbel.*?value=\"__new\".*?</select>.*")));
    }
}
