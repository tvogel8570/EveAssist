package com.eveassist.industry.internal.project.web;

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
 * The Blueprint column of the project page in a real browser, on a project of one Zeta Freighter, whose blueprint is invented:
 * the Typed and Invented buttons are radio inputs drawn as a joined pair, which mark the row unsaved, and the row changes its
 * fields once saved. MockMvc cannot show either: the mark is a script, and which button is pressed is the browser's state.
 */
@Import(TestSignIn.class)
class ProjectInventionBrowserIT extends IntegrationTest {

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
    void signInAndOpenAProject() {
        context = browser.newContext();
        page = context.newPage();
        page.onPageError(pageErrors::add);
        page.navigate(url("/test-sign-in?sub=" + newSub()));
        page.navigate(url("/plans"));
        page.fill("#new-plan-name", "Freighters");
        page.click("#new-plan");
        page.waitForURL("**/plans/*");
        page.locator("#product-search").pressSequentially("zeta freighter");
        page.locator("#search-results button", new Page.LocatorOptions().setHasText("Zeta Freighter")).click();
        page.locator("#products td", new Page.LocatorOptions().setHasText("Zeta Freighter")).waitFor();
        page.navigate(url("/projects"));
        page.click("#start-project");
        page.click("#start-project-confirm");
        page.waitForURL("**/projects/*");
        if (!(Boolean) page.locator("#items").evaluate("details => details.open")) {
            page.click("#items > summary");
        }
    }

    @AfterEach
    void close() {
        context.close();
        assertThat(pageErrors).isEmpty();
    }

    private String url(String path) {
        return "http://localhost:" + port + path;
    }

    private boolean noteShown() {
        return page.locator("#item-form-1020 [data-unsaved-note]").first().isVisible();
    }

    /** The row shows the cells of the choice at once, before it is saved: the developer could not type values after pressing Typed (2026-12-06). */
    @Test
    void pressingTypedShowsTheTypedFieldsAtOnceAndInventedBringsTheCopyBack() {
        assertThat(page.locator("#blueprint-1020 input[value=invented]").isChecked()).isTrue();
        assertThat(page.locator("tr#item-1020 input[name=me]").isVisible()).isFalse();
        assertThat(page.locator("tr#item-1020 input[name=blueprintCostPerRun]").isVisible()).isFalse();
        assertThat(page.locator("#decryptor-1020").isVisible()).isTrue();
        assertThat(noteShown()).isFalse();

        page.locator("#blueprint-1020 input[value=typed]").click();

        // before any save: the typed fields can be reached, the copy's figures and the decryptor are gone
        assertThat(noteShown()).isTrue();
        assertThat(page.locator("tr#item-1020 input[name=me]").isVisible()).isTrue();
        assertThat(page.locator("tr#item-1020 input[name=te]").isVisible()).isTrue();
        assertThat(page.locator("tr#item-1020 input[name=blueprintCostPerRun]").isVisible()).isTrue();
        assertThat(page.locator("#decryptor-1020").isVisible()).isFalse();
        // they start from a copy invented with no decryptor (ME 2, TE 4), not from the plan's 10 and 20
        assertThat(page.inputValue("tr#item-1020 input[name=me]")).isEqualTo("2");
        assertThat(page.inputValue("tr#item-1020 input[name=te]")).isEqualTo("4");
        page.fill("tr#item-1020 input[name=me]", "9");
        page.fill("tr#item-1020 input[name=blueprintCostPerRun]", "123");

        // and back: the copy's cells return, with the decryptor
        page.locator("#blueprint-1020 input[value=invented]").click();
        assertThat(page.locator("tr#item-1020 input[name=me]").isVisible()).isFalse();
        assertThat(page.locator("#decryptor-1020").isVisible()).isTrue();

        // typed again, and saved: what was typed is kept, and the page is drawn as typed
        page.locator("#blueprint-1020 input[value=typed]").click();
        page.click("#save-item-1020");
        page.waitForLoadState();
        assertThat(page.locator("#blueprint-1020 input[value=typed]").isChecked()).isTrue();
        assertThat(page.inputValue("tr#item-1020 input[name=me]")).isEqualTo("9");
        assertThat(page.inputValue("tr#item-1020 input[name=blueprintCostPerRun]")).isEqualTo("123");
        assertThat(page.locator("#decryptor-1020").isVisible()).isFalse();

        // switching back to invented before saving shows the copy again, and saving it keeps the typed values for next time
        page.locator("#blueprint-1020 input[value=invented]").click();
        assertThat(page.locator("#decryptor-1020").isVisible()).isTrue();
        page.click("#save-item-1020");
        page.waitForLoadState();
        assertThat(page.locator("#blueprint-1020 input[value=invented]").isChecked()).isTrue();
        page.locator("#blueprint-1020 input[value=typed]").click();
        assertThat(page.inputValue("tr#item-1020 input[name=me]")).isEqualTo("9");
    }

    private String costButton() {
        return page.locator("#cost-it, #cost-it-current").first().getAttribute("id");
    }

    /** Cost it with edits not saved asks first, and its three answers do what they say (the developer, 2026-12-06). */
    @Test
    void costItWithUnsavedChangesAsksAndCancelChangesNothing() {
        page.locator("#decryptor-1020").selectOption("none");

        page.click("#" + costButton());

        assertThat(page.locator("#unsaved-dialog[open]").count()).isEqualTo(1);
        page.click("#unsaved-dialog [data-close-dialog]");
        assertThat(page.locator("#unsaved-dialog[open]").count()).isZero();
        assertThat(page.locator("#decryptor-1020").inputValue()).isEqualTo("none");
        assertThat(noteShown()).isTrue();
    }

    @Test
    void costItWithNothingUnsavedDoesNotAsk() {
        page.waitForNavigation(() -> page.click("#" + costButton()));

        assertThat(page.locator("#unsaved-dialog[open]").count()).isZero();
    }

    /** Two forms are unsaved, the item's and the project's settings: both are saved, in turn, before the costing (each save changes the version). */
    @Test
    void saveAllAndCostKeepsTheEditsAndCostsThem() {
        page.locator("#decryptor-1020").selectOption("none");
        page.locator("#settings > summary").click();
        page.fill("#settings-form input[name=industry]", "3");
        assertThat(page.locator("form[data-dirty]").count()).isEqualTo(2);

        page.click("#" + costButton());
        page.waitForNavigation(() -> page.click("#unsaved-save"));

        assertThat(page.locator("form[data-dirty]").count()).isZero();
        assertThat(page.locator("#decryptor-1020").inputValue()).isEqualTo("none");
        assertThat(page.inputValue("#settings-form input[name=industry]")).isEqualTo("3");
        assertThat(page.locator("#error").count()).isZero();
    }

    @Test
    void costTheSavedValuesLeavesTheEditsOut() {
        page.locator("#decryptor-1020").selectOption("none");

        page.click("#" + costButton());
        page.waitForNavigation(() -> page.click("#unsaved-proceed"));

        assertThat(page.locator("#decryptor-1020").inputValue()).isEqualTo("cheapest");
    }

    @Test
    void choosingADecryptorMarksTheRow() {
        page.locator("#decryptor-1020").selectOption("none");

        assertThat(noteShown()).isTrue();
    }

    @Test
    void theBreakdownOpensUnderTheRow() {
        var breakdown = page.locator("tr#invention-1020 details");
        assertThat((Boolean) breakdown.evaluate("details => details.open")).isFalse();

        page.click("tr#invention-1020 summary");

        assertThat((Boolean) breakdown.evaluate("details => details.open")).isTrue();
    }
}
