package com.eveassist.watch.internal.web;

import static com.microsoft.playwright.assertions.PlaywrightAssertions.assertThat;
import static org.assertj.core.api.Assertions.assertThat;

import com.eveassist.IntegrationTest;
import com.eveassist.identity.internal.TestSignIn;
import com.eveassist.watch.WatchFixture;
import com.microsoft.playwright.Browser;
import com.microsoft.playwright.BrowserContext;
import com.microsoft.playwright.Page;
import com.microsoft.playwright.Playwright;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.context.annotation.Import;
import org.springframework.jdbc.core.simple.JdbcClient;

/** Setting up an alert in a real browser, which checks what HTML alone cannot: the preview that htmx updates, and the confirmations. */
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
@Import(TestSignIn.class)
class AlertPagesBrowserIT extends IntegrationTest {

    private static Playwright playwright;
    private static Browser browser;

    @LocalServerPort
    int port;
    @Autowired
    JdbcClient jdbc;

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
    void open() {
        context = browser.newContext(new Browser.NewContextOptions().setViewportSize(1200, 900));
        page = context.newPage();
        page.onPageError(pageErrors::add);
    }

    @AfterEach
    void close() {
        context.close();
        assertThat(pageErrors).isEmpty();
    }

    private String url(String path) {
        return "http://localhost:" + port + path;
    }

    private void shot(String name) {
        var folder = System.getProperty("screenshots", System.getenv("SCREENSHOTS"));
        if (folder != null) {
            page.screenshot(new Page.ScreenshotOptions().setPath(Path.of(folder, name + ".png")).setFullPage(true));
        }
    }

    @Test
    void anAlertIsSetUpPreviewedAndTurnedOffAgain() {
        var sub = newSub();
        var character = WatchFixture.character(jdbc, viewerFor(sub), WatchFixture.eveId());
        page.navigate(url("/test-sign-in?sub=" + sub));
        page.navigate(url("/characters/" + character + "/alerts"));
        page.click("#turn-on");
        page.click("#add-destination");
        page.fill("#destination-form [name=name]", "Corp Slack");
        page.fill("#destination-form [name=token]", "xoxb-secret");
        shot("destination-form");
        page.click("#save-destination");

        // saving brings the user back to the character, with the first rule's form open
        page.waitForURL("**/characters/*/alerts?destination");
        assertThat(page.getByText("Now make your first rule")).isVisible();
        assertThat(page.locator("#preview")).containsText("@channel");
        page.selectOption("#rule-form [name=ping]", "NONE");
        assertThat(page.locator("#preview")).not().containsText("@channel");
        page.locator("#intro").pressSequentially("Form up now");
        assertThat(page.locator("#preview")).containsText("Form up now");
        page.fill("#rule-form [name=channel]", "#alerts");
        shot("rule-form");
        page.click("#save-rule");

        assertThat(page.locator("#rules")).containsText("Corp Slack #alerts");
        shot("rules");
        page.click("#turn-off");
        assertThat(page.locator("#confirm-off")).isVisible();
        page.waitForTimeout(500); // the dropdown fades in
        shot("turn-off");
        page.click("#confirm-off");
        assertThat(page.locator("#turn-on")).isVisible();

        page.navigate(url("/alerts/destinations"));
        shot("destinations");
        page.navigate(url("/characters"));
        shot("characters");
    }
}
