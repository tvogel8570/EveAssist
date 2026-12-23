package com.eveassist.watch.internal.web;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.oidcLogin;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.csrf;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;

import com.eveassist.IntegrationTest;
import com.eveassist.identity.Viewer;
import com.eveassist.watch.WatchFixture;
import com.eveassist.watch.internal.DestinationService;
import com.eveassist.watch.internal.RuleService;
import com.eveassist.watch.internal.WatchConsentService;
import java.util.UUID;
import org.springframework.test.web.servlet.request.RequestPostProcessor;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.test.web.servlet.MockMvc;

/** The alert pages over HTTP: that they render in each state, and that one account cannot reach another's. */
@AutoConfigureMockMvc
class AlertPagesIT extends IntegrationTest {

    @Autowired
    MockMvc mvc;
    @Autowired
    WatchConsentService consent;
    @Autowired
    DestinationService destinations;
    @Autowired
    RuleService rules;
    @Autowired
    JdbcClient jdbc;

    private String sub;
    private Viewer viewer;
    private UUID character;

    @BeforeEach
    void setUp() {
        sub = newSub();
        viewer = viewerFor(sub);
        character = WatchFixture.character(jdbc, viewer, WatchFixture.eveId());
    }

    private RequestPostProcessor signedIn(String sub) {
        return oidcLogin().idToken(token -> token.subject(sub))
                .authorities(new SimpleGrantedAuthority("ROLE_USER"));
    }

    private String page(String path) throws Exception {
        var response = mvc.perform(get(path).with(signedIn(sub))).andReturn().getResponse();
        assertThat(response.getStatus()).as(path).isEqualTo(200);
        return response.getContentAsString();
    }

    @Test
    void thePageFollowsTheSetupStepByStep() throws Exception {
        var path = "/characters/" + character + "/alerts";
        assertThat(page(path)).contains("turn-on").doesNotContain("turn-off");

        consent.turnOn(viewer, character);
        assertThat(page(path)).contains("add-destination").doesNotContain("rule-form");

        destinations.createSlack(viewer, "Corp Slack", "xoxb-secret");
        assertThat(page(path)).contains("rule-form").contains("Customs office under attack").doesNotContain("xoxb");
        assertThat(page(path)).contains("confirm-off");
        assertThat(page("/characters")).contains("setup not finished");
    }

    @Test
    void fuelAndThePowerAlertsHaveTheirOwnStructureColumn() throws Exception {
        consent.turnOn(viewer, character);
        destinations.createSlack(viewer, "Corp Slack", "xoxb-secret");
        var form = page("/characters/" + character + "/alerts?new");

        var attacks = form.indexOf("Structures</legend>");
        var power = form.indexOf("Structures, fuel and power</legend>");
        var starbases = form.indexOf("Starbases</legend>");
        assertThat(attacks).isPositive().isLessThan(power);
        assertThat(power).isLessThan(starbases);
        assertThat(form.indexOf("value=\"STRUCTURE_DESTROYED\"")).isBetween(attacks, power);
        for (var type : new String[] {"STRUCTURE_FUEL", "STRUCTURE_SERVICES_OFFLINE", "STRUCTURE_LOW_POWER",
                "STRUCTURE_HIGH_POWER"}) {
            assertThat(form.indexOf("value=\"" + type + "\"")).as(type).isBetween(power, starbases);
        }
    }

    @Test
    void aRuleIsSavedFromTheFormAndAFailedTestKeepsWhatWasTyped() throws Exception {
        consent.turnOn(viewer, character);
        var destination = destinations.createSlack(viewer, "Corp Slack", "xoxb-secret").id();

        var tested = mvc.perform(post("/characters/{id}/alerts/test", character).with(signedIn(sub)).with(csrf())
                        .param("destination", destination.toString()).param("channel", "#typed-channel")
                        .param("types", "POCO_ATTACKED").param("ping", "NONE").param("layout", "SHORT"))
                .andReturn().getResponse().getContentAsString();
        // the test profile points Slack at a closed port
        assertThat(tested).contains("The test message was not sent").contains("#typed-channel")
                .doesNotContain("xoxb");

        var saved = mvc.perform(post("/characters/{id}/alerts/rules", character).with(signedIn(sub)).with(csrf())
                .param("destination", destination.toString()).param("channel", "#alerts")
                .param("types", "POCO_ATTACKED").param("ping", "EVERYONE").param("layout", "FULL")
                .param("intro", "<b>form up</b>")).andReturn().getResponse();

        assertThat(saved.getStatus()).isEqualTo(302);
        assertThat(rules.rules(viewer, character)).hasSize(1);
        assertThat(page("/characters/" + character + "/alerts?edit=" + rules.rules(viewer, character).getFirst().id()))
                .contains("&lt;b&gt;form up").doesNotContain("<b>form up");
        assertThat(page("/alerts/destinations")).contains("Corp Slack").contains("used by Watched Alt")
                .doesNotContain("xoxb");
    }

    @Test
    void lostPermissionShowsOnTheCardAndOnThePage() throws Exception {
        consent.turnOn(viewer, character);
        var destination = destinations.createSlack(viewer, "Corp Slack", "xoxb-secret").id();
        rules.create(viewer, character, WatchFixture.rule(destination));
        assertThat(page("/characters")).doesNotContain("needs attention");

        jdbc.sql("UPDATE character SET scopes = '{}' WHERE public_id = ?").param(character).update();

        assertThat(page("/characters")).contains("needs attention");
        assertThat(page("/characters/" + character + "/alerts")).contains("no longer lets")
                .contains("give-permission");
    }

    @Test
    void anotherAccountGetsNotFound() throws Exception {
        consent.turnOn(viewer, character);
        var stranger = newSub();
        viewerFor(stranger);

        for (var request : new org.springframework.test.web.servlet.RequestBuilder[] {
                get("/characters/{id}/alerts", character).with(signedIn(stranger)),
                post("/characters/{id}/alerts/off", character).with(signedIn(stranger)).with(csrf()) }) {
            assertThat(mvc.perform(request).andReturn().getResponse().getStatus()).isEqualTo(404);
        }
        assertThat(consent.on(viewer, character)).isTrue();
    }
}
