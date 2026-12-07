package com.eveassist.industry.internal.facility.web;

import static org.assertj.core.api.Assertions.assertThat;

import com.eveassist.IntegrationTest;
import com.eveassist.identity.internal.TestSignIn;
import com.microsoft.playwright.Browser;
import com.microsoft.playwright.BrowserContext;
import com.microsoft.playwright.Page;
import com.microsoft.playwright.Playwright;
import java.util.ArrayList;
import java.util.List;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.context.annotation.Import;

/**
 * The facility pages in a real browser: the parts drawn again as the form changes, the solar system search, adding from a
 * project's page, and the delete that asks first.
 */
@Import(TestSignIn.class)
class FacilityBrowserIT extends IntegrationTest {

    private static Playwright playwright;
    private static Browser browser;

    @LocalServerPort
    int port;

    private BrowserContext context;
    private Page page;
    private final List<String> pageErrors = new ArrayList<>();

    @BeforeAll
    static void startBrowser() {
        playwright = Playwright.create();
        browser = playwright.chromium().launch();
    }

    @AfterAll
    static void stopBrowser() {
        browser.close();
        playwright.close();
    }

    @BeforeEach
    void signIn() {
        context = browser.newContext();
        page = context.newPage();
        page.onPageError(pageErrors::add);
        page.navigate(url("/test-sign-in?sub=" + newSub()));
    }

    @AfterEach
    void close() {
        context.close();
        assertThat(pageErrors).isEmpty();
    }

    private String url(String path) {
        return "http://localhost:" + port + path;
    }

    /** Adds a facility on its own page, which the list's Add button opens. */
    private void addFacility(String name, String structure, String index) {
        page.click("#add-facility");
        page.waitForURL("**/facilities/new**");
        page.fill("#facility-name", name);
        if (structure != null) {
            page.selectOption("#facility-structure", structure);
            page.locator("#bonuses-from-sde").waitFor();
        }
        page.fill("input[name=index-manufacturing]", index);
        page.click("#save-facility");
    }

    @Test
    void choosingAStructureDrawsItsServicesAndRigsAndTheSummaryFollowsTheForm() {
        page.navigate(url("/facilities/new"));
        page.fill("#facility-name", "Dodenvale Azbel");

        page.selectOption("#facility-structure", "35826");
        // before, the structure was not said, which offers every service module and no rigs
        page.locator("#bonuses-from-sde").waitFor();
        assertThat(page.locator("#facility-services").textContent()).contains("Standup Research Lab I");
        assertThat(page.locator("#rig-1 option").allTextContents()).contains("Standup L-Set Blueprint Copy Optimization I");
        assertThat(page.locator("#summary-copying").textContent()).contains("not offered here");
        assertThat(page.locator("#facility-form [data-unsaved-note]").isVisible()).isTrue();

        // a service ticked and an index typed: the summary is worked out again when the box is left, and the box keeps what was typed
        page.check("input[name=service][value=research_lab]");
        page.fill("input[name=index-copying]", "3.7285");
        page.press("input[name=index-copying]", "Tab");
        page.waitForCondition(() -> page.locator("#summary-copying").textContent().contains("3.7285%"));
        assertThat(page.inputValue("input[name=index-copying]")).isEqualTo("3.7285");
    }

    @Test
    void aSystemIsPickedFromWhatIsTypedAndTheRigsScaleByItsSecurity() {
        page.navigate(url("/facilities/new"));
        page.selectOption("#facility-structure", "35826");
        page.locator("#bonuses-from-sde").waitFor();
        page.check("input[name=service][value=research_lab]");
        page.selectOption("#rig-1", "43729");

        page.locator("#system-search").pressSequentially("tam");
        page.locator("#system-results button", new Page.LocatorOptions().setHasText("Tama")).click();
        page.locator("#facility-system").waitFor();

        assertThat(page.locator("#facility-system").textContent()).isEqualTo("Tama");
        // the rig's own line says what it gives there
        page.waitForCondition(() -> page.locator("#rig-1-effect").textContent().contains("time −38%"));
        assertThat(page.locator("#rig-1-effect").textContent()).contains("Copying").contains("×").contains("Low-sec");
        // low-sec: the copy rig's 20% time is ×1.9, and the rig chosen is kept
        page.waitForCondition(() -> page.locator("#summary-copying").textContent().contains("time −38%"));
        assertThat(page.inputValue("#rig-1")).isEqualTo("43729");

        // no system: the search and the band are back
        page.click("[data-pick-system='']");
        page.locator("#system-search").waitFor();
        assertThat(page.locator("#facility-band").isVisible()).isTrue();
    }

    /** As the developer asked (2026-12-03): type "doden", press Down and Enter, and Dodenvale is chosen. */
    @Test
    void aSystemIsChosenWithTheArrowKeysAndEnter() {
        page.navigate(url("/facilities/new"));

        page.locator("#system-search").pressSequentially("doden");
        page.locator("#system-results button").first().waitFor();
        page.keyboard().press("ArrowDown");
        assertThat(page.evaluate("document.activeElement.dataset.pickSystem")).isEqualTo("30003814");
        page.keyboard().press("Enter");

        page.locator("#facility-system").waitFor();
        assertThat(page.locator("#facility-system").textContent()).isEqualTo("Dodenvale");
    }

    @Test
    void enterInTheSystemBoxPicksTheFirstSystemAndDoesNotSaveTheForm() {
        page.navigate(url("/facilities/new"));
        page.fill("#facility-name", "Not saved yet");

        page.locator("#system-search").pressSequentially("tam");
        page.locator("#system-results button").first().waitFor();
        page.keyboard().press("Enter");

        page.locator("#facility-system").waitFor();
        assertThat(page.locator("#facility-system").textContent()).isEqualTo("Tama");
        assertThat(page.url()).endsWith("/facilities/new");
    }

    @Test
    void choosingAnNpcStationProposesItsTaxAndOffersAFactoryAndALaboratory() {
        page.navigate(url("/facilities/new"));
        page.fill("input[name=tax-invention]", "1");

        page.selectOption("#facility-structure", "npc_station");
        page.locator("input[name=service][value=npc_factory]").waitFor();

        assertThat(page.inputValue("input[name=tax-manufacturing]")).isEqualTo("0.25");
        assertThat(page.inputValue("input[name=tax-invention]")).isEqualTo("1");
        assertThat(page.locator("#facility-fitting").textContent()).contains("An NPC station has no rigs.");
    }

    private void startProject() {
        page.navigate(url("/plans"));
        page.fill("#new-plan-name", "Plan");
        page.click("#new-plan");
        page.waitForURL("**/plans/*");
        page.locator("#product-search").pressSequentially("hauler");
        page.locator("#search-results button", new Page.LocatorOptions().setHasText("Test Hauler")).first().click();
        page.locator("#products td", new Page.LocatorOptions().setHasText("Test Hauler")).first().waitFor();
        page.navigate(url("/projects"));
        page.click("#start-project");
        page.click("#start-project-confirm");
        page.waitForURL("**/projects/*");
    }

    @Test
    void theDefaultFacilityDropdownLeadsToTheFacilitiesPageAndAFacilityAddedThereReturnsToTheProject() {
        startProject();
        var project = page.url();
        page.click("#settings > summary");

        page.selectOption("#default-facility", "__new");
        page.waitForURL("**/facilities?project=*");
        assertThat(page.locator("#back-to-project").isVisible()).isTrue();

        addFacility("Quick Azbel", "35826", "2.16");
        page.waitForURL("**#settings");

        // back on the project, at its Settings (which the user had opened, so it is open), and the new facility can be chosen
        assertThat(page.url()).isEqualTo(project + "#settings");
        assertThat(page.locator("#default-facility option", new Page.LocatorOptions().setHasText("Quick Azbel")).count()).isEqualTo(1);
        page.selectOption("#default-facility", new com.microsoft.playwright.options.SelectOption().setLabel("Quick Azbel"));
        page.click("#save-settings");
        page.waitForLoadState();
        assertThat(page.locator("#default-facility option:checked").textContent()).contains("Quick Azbel");
    }

    @Test
    void theEntryThatLeadsAwayIsNotAValueSoTheFormIsNotMarkedUnsavedAndTheDropdownGoesBack() {
        startProject();
        page.click("#settings > summary");
        // the state is read in the same script call that makes the choice, before the page it leads to starts to open
        @SuppressWarnings("unchecked")
        var state = (java.util.Map<String, Object>) page.evaluate("""
                () => {
                    const select = document.querySelector('#default-facility');
                    select.value = '__new';
                    select.dispatchEvent(new Event('change', {bubbles: true}));
                    return {
                        value: select.value,
                        formDirty: document.querySelector('#settings-form').hasAttribute('data-dirty'),
                        sectionDirty: document.querySelector('#settings').hasAttribute('data-dirty')
                    };
                }
                """);

        assertThat(state.get("value")).isEqualTo("");
        assertThat(state.get("formDirty")).isEqualTo(false);
        assertThat(state.get("sectionDirty")).isEqualTo(false);
    }

    @Test
    void comingBackWithTheBrowsersBackButtonFindsTheDropdownAsItWas() {
        startProject();
        var project = page.url();
        page.click("#settings > summary");

        page.selectOption("#default-facility", "__new");
        page.waitForURL("**/facilities?project=*");
        page.goBack();
        page.waitForURL(project);

        assertThat(page.inputValue("#default-facility")).isEmpty();
    }

    @Test
    void anAddedFacilityIsListedAndItsPageShowsWhatWasSaved() {
        page.navigate(url("/facilities"));
        addFacility("Dodenvale Azbel", "35826", "2.16");
        page.waitForURL("**/facilities");

        assertThat(page.locator("#facility-list").textContent()).contains("Dodenvale Azbel").contains("Azbel").contains("indices typed today");
        page.click("#facility-list a:has-text('Edit')");
        page.waitForURL("**/facilities/*");
        assertThat(page.inputValue("input[name=index-manufacturing]")).isEqualTo("2.16");
        assertThat(page.inputValue("#facility-structure")).isEqualTo("35826");
    }

    @Test
    void deletingAsksFirstAndThenRemovesTheFacility() {
        page.navigate(url("/facilities"));
        addFacility("Doomed", null, "1");
        page.waitForURL("**/facilities");
        assertThat(page.locator("#facility-list").textContent()).contains("Doomed");

        page.click("[id^=delete-]:not([id^=delete-confirm])");
        assertThat(page.locator("[id^=delete-confirm-]").isVisible()).isTrue();
        assertThat(page.locator("#facility-list").textContent()).contains("0 draft projects use it");
        page.click("[id^=delete-confirm-]");
        page.waitForURL("**/facilities");

        assertThat(page.locator("#no-facilities").isVisible()).isTrue();
        assertThat(page.locator("#deleted").textContent()).contains("Facility deleted");
    }
}
