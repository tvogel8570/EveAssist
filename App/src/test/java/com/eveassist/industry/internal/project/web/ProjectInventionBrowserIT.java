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

    @Test
    void pressingTypedMarksTheRowAndSavingItShowsTheTypedFields() {
        assertThat(page.locator("#blueprint-1020 input[value=invented]").isChecked()).isTrue();
        assertThat(page.locator("tr#item-1020 input[name=me]").count()).isZero();
        assertThat(noteShown()).isFalse();

        page.locator("#blueprint-1020 input[value=typed]").click();

        assertThat(noteShown()).isTrue();
        page.click("#save-item-1020");
        page.waitForLoadState();
        assertThat(page.locator("#blueprint-1020 input[value=typed]").isChecked()).isTrue();
        assertThat(page.locator("tr#item-1020 input[name=me]").isVisible()).isTrue();
        assertThat(page.locator("#decryptor-1020").count()).isZero();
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
