package com.eveassist.inventory.internal;

import static org.assertj.core.api.Assertions.assertThat;
import static org.awaitility.Awaitility.await;
import static org.hamcrest.Matchers.containsString;
import static org.hamcrest.Matchers.not;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.csrf;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.oidcLogin;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.redirectedUrl;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.eveassist.IntegrationTest;
import com.eveassist.esi.CharacterAsset;
import com.eveassist.identity.Viewer;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ThreadLocalRandom;
import java.util.concurrent.TimeUnit;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.request.RequestPostProcessor;

/** The inventory page for each state a character can be in, and the polling that follows a running fetch. */
@AutoConfigureMockMvc
class InventoryPageIT extends IntegrationTest {

    private static final String ASSETS = "esi-assets.read_assets.v1";

    @Autowired
    MockMvc mvc;

    @Autowired
    JdbcClient jdbc;

    @Autowired
    AssetFetcher fetcher;

    private RequestPostProcessor signedInAs(String sub) {
        return oidcLogin().idToken(token -> token.subject(sub)).authorities(new SimpleGrantedAuthority("ROLE_USER"));
    }

    private long link(Viewer viewer, String name, String state, String... scopes) {
        var eveId = 2_000_000_000L + ThreadLocalRandom.current().nextInt(1_000_000_000);
        jdbc.sql("""
                INSERT INTO character (public_id, owner_account_id, eve_character_id, name, owner_hash, scopes, state)
                VALUES (:id, :owner, :eve, :name, 'hash', :scopes, :state)
                """)
                .param("id", UUID.randomUUID()).param("owner", viewer.accountId().value()).param("eve", eveId)
                .param("name", name).param("scopes", scopes).param("state", state)
                .update();
        return eveId;
    }

    private void awaitIdle(Viewer viewer) {
        await().atMost(10, TimeUnit.SECONDS).until(() -> !fetcher.anyRunning(viewer));
    }

    @Test
    void aSignedOutRefreshFormPostGoesToSignInAndNotToAnErrorPage() throws Exception {
        // the session ended while the page sat open: the form still carries its old token, and the browser sends no htmx header
        mvc.perform(post("/inventory/refresh").param("_csrf", "a-token-of-the-ended-session"))
                .andExpect(status().isFound())
                .andExpect(org.springframework.test.web.servlet.result.MockMvcResultMatchers
                        .redirectedUrl("/oauth2/authorization/keycloak"));
    }

    @Test
    void showsAnEmptyStateWithNoCharacters() throws Exception {
        var sub = newSub();
        viewerFor(sub);

        mvc.perform(get("/inventory").with(signedInAs(sub)))
                .andExpect(status().isOk())
                .andExpect(content().string(containsString("id=\"no-assets\"")))
                .andExpect(content().string(containsString("id=\"nav-inventory\"")))
                .andExpect(content().string(not(containsString("??"))));
    }

    @Test
    void thePageLoadingItsStatusFetchesAndALaterLookShowsTheResult() throws Exception {
        var sub = newSub();
        var viewer = viewerFor(sub);
        var eveId = link(viewer, "Alt One", "ACTIVE", ASSETS);
        esi.assetsOf(eveId, List.of(new CharacterAsset(1, 34, 1500, 60003760L, "station", "Hangar", false, null),
                new CharacterAsset(2, 35, 20, 60003760L, "station", "Hangar", false, null)));

        mvc.perform(get("/inventory").with(signedInAs(sub))).andExpect(status().isOk());
        mvc.perform(get("/inventory/status").param("start", "1").with(signedInAs(sub))).andExpect(status().isOk());
        awaitIdle(viewer);

        // a plain look at the status does not start a fetch, so it shows the settled result
        var page = mvc.perform(get("/inventory/status").with(signedInAs(sub)))
                .andExpect(content().string(not(containsString("??"))))
                .andReturn().getResponse().getContentAsString();
        assertThat(page).contains("Alt One", "Up to date").containsPattern("<td class=\"num\">\\s*<span>2</span>");
        assertThat(page).contains(" UTC");
    }

    @Test
    void saysWhenEveWillNextHaveNewAssetsAsTheEarliestOfTheCharacters() throws Exception {
        var sub = newSub();
        var viewer = viewerFor(sub);
        var later = link(viewer, "Later One", "ACTIVE", ASSETS);
        var sooner = link(viewer, "Sooner One", "ACTIVE", ASSETS);
        var first = java.time.Instant.now().plusSeconds(1800).truncatedTo(java.time.temporal.ChronoUnit.MINUTES);
        esi.assetsOf(later, List.of());
        esi.assetsExpireAt(later, first.plusSeconds(1800));
        esi.assetsOf(sooner, List.of());
        esi.assetsExpireAt(sooner, first);
        mvc.perform(get("/inventory/status").param("start", "1").with(signedInAs(sub)));
        awaitIdle(viewer);

        var page = mvc.perform(get("/inventory/status").with(signedInAs(sub)))
                .andReturn().getResponse().getContentAsString();
        var shown = java.time.format.DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm")
                .withZone(java.time.ZoneOffset.UTC).format(first);
        assertThat(page).contains("id=\"next-data\"", "until " + shown + " UTC").doesNotContain("??");

        esi.assetsExpireAt(sooner, java.time.Instant.now().minusSeconds(5));
        mvc.perform(get("/inventory/status").with(signedInAs(sub)))
                .andExpect(content().string(containsString("EVE may have newer assets now")));
    }

    @Test
    void saysNothingAboutTheNextTimeWhenNoCharacterCanBeFetched() throws Exception {
        var sub = newSub();
        link(viewerFor(sub), "Refused One", "NEEDS_REAUTHORIZATION", ASSETS);

        mvc.perform(get("/inventory/status").with(signedInAs(sub)))
                .andExpect(content().string(not(containsString("next-data"))));
    }

    @Test
    void saysHowManyStructuresHaveANameOnlyWhenThereAreStructures() throws Exception {
        var sub = newSub();
        var viewer = viewerFor(sub);
        var eveId = link(viewer, "Alt One", "ACTIVE", ASSETS, "esi-universe.read_structures.v1");
        esi.assetsOf(eveId, List.of(
                new CharacterAsset(1, 34, 5, 1_000_000_000_001L, "item", "Hangar", false, null),
                new CharacterAsset(2, 34, 5, 1_000_000_000_002L, "item", "Hangar", false, null),
                new CharacterAsset(3, 34, 5, 60003760L, "station", "Hangar", false, null)));
        esi.structure(1_000_000_000_001L, com.eveassist.esi.StructureLookup.found("Alpha", 30000142));
        mvc.perform(get("/inventory/status").param("start", "1").with(signedInAs(sub)));
        awaitIdle(viewer);

        mvc.perform(get("/inventory/status").with(signedInAs(sub)))
                .andExpect(content().string(containsString("1 of 2 structures named")))
                .andExpect(content().string(not(containsString("??"))));

        var plainSub = newSub();
        link(viewerFor(plainSub), "No Structures", "ACTIVE", ASSETS);
        mvc.perform(get("/inventory/status").with(signedInAs(plainSub)))
                .andExpect(content().string(not(containsString("structures named"))));
    }

    @Test
    void showsEachStateWithItsOwnWordsAndAPathToFixIt() throws Exception {
        var sub = newSub();
        var viewer = viewerFor(sub);
        link(viewer, "Refused One", "NEEDS_REAUTHORIZATION", ASSETS);
        link(viewer, "No Scope One", "ACTIVE", "esi-universe.read_structures.v1");
        var broken = link(viewer, "Broken One", "ACTIVE", ASSETS);
        esi.failAssets(broken, "ESI is throttling char-asset for another 9 s");
        mvc.perform(get("/inventory/status").param("start", "1").with(signedInAs(sub)));
        awaitIdle(viewer);

        var page = mvc.perform(get("/inventory/status").with(signedInAs(sub)))
                .andExpect(status().isOk())
                .andExpect(content().string(not(containsString("??"))))
                .andReturn().getResponse().getContentAsString();

        assertThat(page).contains("Needs authorization", "Needs permission for assets", "Could not update",
                "ESI is throttling char-asset for another 9 s");
        assertThat(page).contains("href=\"/characters\"");
    }

    @Test
    void theFailureBadgesNameTheCharactersTheyCountOnHover() throws Exception {
        var sub = newSub();
        var viewer = viewerFor(sub);
        link(viewer, "Zed Refused", "NEEDS_REAUTHORIZATION", ASSETS);
        link(viewer, "Amy No Scope", "ACTIVE", "esi-universe.read_structures.v1");
        link(viewer, "Evil <b>\"Name\"", "NEEDS_REAUTHORIZATION", ASSETS);
        var broken = link(viewer, "Fay Failed", "ACTIVE", ASSETS);
        link(viewer, "Fine One", "ACTIVE", ASSETS);
        esi.failAssets(broken, "ESI is throttling char-asset for another 9 s");
        mvc.perform(get("/inventory/status").param("start", "1").with(signedInAs(sub)));
        awaitIdle(viewer);

        var page = mvc.perform(get("/inventory/status").with(signedInAs(sub)))
                .andExpect(status().isOk())
                .andExpect(content().string(not(containsString("??"))))
                .andReturn().getResponse().getContentAsString();

        // the badge for characters that need authorization lists them, sorted, with a name from the game escaped
        assertThat(page).contains("title=\"Amy No Scope, Evil &lt;b&gt;&quot;Name&quot;, Zed Refused\"");
        assertThat(page).contains("aria-label=\"3 need authorization: Amy No Scope, Evil &lt;b&gt;&quot;Name&quot;, Zed Refused\"");
        // the badge for a failed fetch lists its character
        assertThat(page).contains("title=\"Fay Failed\"");
        // no markup from a name gets into the page, and the badge keeps its words and classes
        assertThat(page).doesNotContain("<b>\"Name\"");
        assertThat(page).contains("badge badge-error badge-outline py-3").contains("3 need authorization")
                .contains("1 could not update");
        // the badge for characters that are fine has no list
        assertThat(page).doesNotContain("Fine One, ").doesNotContain("title=\"Fine One\"");
    }

    @Test
    void aBadgeWithNoNamesIsPlain() throws Exception {
        var sub = newSub();
        var viewer = viewerFor(sub);
        link(viewer, "Only One", "ACTIVE", ASSETS);
        mvc.perform(get("/inventory/status").param("start", "1").with(signedInAs(sub)));
        awaitIdle(viewer);

        var page = mvc.perform(get("/inventory/status").with(signedInAs(sub))).andReturn().getResponse()
                .getContentAsString();

        assertThat(page).doesNotContain("need authorization").doesNotContain("could not update");
    }

    @Test
    void keepsPollingOnlyWhileAFetchRuns() throws Exception {
        var sub = newSub();
        var viewer = viewerFor(sub);
        var eveId = link(viewer, "Alt One", "ACTIVE", ASSETS);
        var gate = new CountDownLatch(1);
        esi.holdAssetCalls(gate);
        mvc.perform(get("/inventory/status").param("start", "1").with(signedInAs(sub)));
        await().atMost(5, TimeUnit.SECONDS).until(() -> fetcher.anyRunning(viewer));

        mvc.perform(get("/inventory/status").with(signedInAs(sub)))
                .andExpect(content().string(containsString("hx-get=\"/inventory/status\"")))
                .andExpect(content().string(containsString("Updating")));

        gate.countDown();
        awaitIdle(viewer);
        assertThat(esi.assetsAsked()).contains(eveId);

        mvc.perform(get("/inventory/status").with(signedInAs(sub)))
                .andExpect(content().string(not(containsString("hx-get"))))
                .andExpect(content().string(containsString("Up to date")));
    }

    @Test
    void openingThePageStartsNoFetchAndAsksForOneOnceItIsOnScreen() throws Exception {
        var sub = newSub();
        var viewer = viewerFor(sub);
        link(viewer, "Alt One", "ACTIVE", ASSETS);
        var gate = new CountDownLatch(1);
        esi.holdAssetCalls(gate);

        var page = mvc.perform(get("/inventory").with(signedInAs(sub))).andExpect(status().isOk())
                .andReturn().getResponse().getContentAsString();

        // answered from what is stored, with nothing running and no ESI call made yet
        assertThat(fetcher.anyRunning(viewer)).isFalse();
        assertThat(esi.assetsAsked()).isEmpty();
        // the status block starts the fetch when it loads, and keeps asking while it runs
        assertThat(page).contains("hx-get=\"/inventory/status?start=1\"").contains("hx-trigger=\"load\"");

        mvc.perform(get("/inventory/status").param("start", "1").with(signedInAs(sub)))
                .andExpect(content().string(containsString("hx-get=\"/inventory/status\"")))
                .andExpect(content().string(containsString("hx-trigger=\"every 2s\"")));
        await().atMost(5, TimeUnit.SECONDS).until(() -> fetcher.anyRunning(viewer));
        gate.countDown();
        awaitIdle(viewer);
    }

    @Test
    void theRefreshButtonQueuesAFetchAndComesBack() throws Exception {
        var sub = newSub();
        var viewer = viewerFor(sub);
        var eveId = link(viewer, "Alt One", "ACTIVE", ASSETS);

        mvc.perform(post("/inventory/refresh").with(signedInAs(sub)).with(csrf()))
                .andExpect(redirectedUrl("/inventory"));
        awaitIdle(viewer);

        assertThat(esi.assetsAsked()).contains(eveId);
    }

    @Test
    void showsNothingOfAnotherAccountsCharacters() throws Exception {
        var other = viewerFor(newSub());
        link(other, "Someone Else", "ACTIVE", ASSETS);
        var sub = newSub();
        viewerFor(sub);

        mvc.perform(get("/inventory").with(signedInAs(sub)))
                .andExpect(content().string(not(containsString("Someone Else"))));
    }

    @Test
    void escapesACharacterNameThatHoldsMarkup() throws Exception {
        var sub = newSub();
        link(viewerFor(sub), "<script>alert(1)</script>", "ACTIVE", ASSETS);

        mvc.perform(get("/inventory/status").with(signedInAs(sub)))
                .andExpect(content().string(not(containsString("<script>alert(1)"))))
                .andExpect(content().string(containsString("&lt;script&gt;alert(1)")));
    }

    @Test
    void theAddressesNeedASignedInUserAndARefreshNeedsACsrfToken() throws Exception {
        mvc.perform(get("/inventory")).andExpect(status().is3xxRedirection());
        mvc.perform(get("/inventory/status")).andExpect(status().is3xxRedirection());
        var sub = newSub();
        viewerFor(sub);
        mvc.perform(post("/inventory/refresh").with(signedInAs(sub))).andExpect(status().isForbidden());
    }

    @Test
    void theRefreshButtonAsksForContainerNamesAgainAndOpeningThePageDoesNot() throws Exception {
        var sub = newSub();
        var viewer = viewerFor(sub);
        var eveId = link(viewer, "Alt One", "ACTIVE", ASSETS);
        esi.assetsOf(eveId, List.of(
                new CharacterAsset(10, 1001, 1, 60003760L, "station", "Hangar", true, null),
                new CharacterAsset(11, 34, 5, 10, "item", "Unlocked", false, null)));
        esi.itemNamed(10, "Old name");
        mvc.perform(get("/inventory/status").param("start", "1").with(signedInAs(sub)));
        awaitIdle(viewer);
        esi.assetsUnchanged(eveId);
        esi.itemNamed(10, "New name");
        var callsBefore = esi.namesAsked().size();

        // opening the page asks for the fetch, and an unchanged list means no names call
        mvc.perform(get("/inventory/status").param("start", "1").with(signedInAs(sub)));
        awaitIdle(viewer);
        assertThat(esi.namesAsked()).hasSize(callsBefore);

        mvc.perform(post("/inventory/refresh").with(signedInAs(sub)).with(csrf()))
                .andExpect(redirectedUrl("/inventory"));
        awaitIdle(viewer);

        assertThat(esi.namesAsked()).hasSize(callsBefore + 1);
        assertThat(jdbc.sql("SELECT name FROM character_asset WHERE item_id = 10").query(String.class).list())
                .contains("New name");
    }
}
