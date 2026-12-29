package com.eveassist.planetary.internal.web;

import static org.assertj.core.api.Assertions.assertThat;

import com.eveassist.IntegrationTest;
import com.eveassist.identity.internal.TestSignIn;
import com.microsoft.playwright.Page;
import com.microsoft.playwright.Playwright;
import java.util.ArrayList;
import org.junit.jupiter.api.Test;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.context.annotation.Import;

/** Finding a system, planning it and coming back by the page's address, in a real browser. */
@Import(TestSignIn.class)
class PlannerBrowserIT extends IntegrationTest {

    @LocalServerPort
    int port;

    @Test
    void searchesASystemPlansItAndKeepsThePlanOnReload() {
        var errors = new ArrayList<String>();
        try (var playwright = Playwright.create(); var browser = playwright.chromium().launch()) {
            var page = browser.newPage();
            page.onPageError(errors::add);
            page.navigate("http://localhost:" + port + "/test-sign-in?sub=" + newSub());
            page.navigate("http://localhost:" + port + "/planetary");
            page.locator("a[role=tab]", new Page.LocatorOptions().setHasText("System planner")).click();
            page.fill("#planner-pilots", "4");
            page.check("#planner-nojumpy");
            // the list fills as the name is typed, and keeps what was entered but not yet applied
            page.locator("#planner-search").pressSequentially("jit");
            page.locator("#planner-systems a", new Page.LocatorOptions().setHasText("Jita")).click();
            page.locator("#planner-placed").waitFor();
            var address = page.url();
            var planets = page.locator("#planner-planet-list").textContent();

            page.reload();

            assertThat(address).contains("system=30000142", "pilots=4", "nojumpy=1");
            assertThat(page.isChecked("#planner-nojumpy")).isTrue();
            assertThat(page.inputValue("#planner-pilots")).isEqualTo("4");
            assertThat(page.locator("#planner-planet-list").textContent()).isEqualTo(planets).contains("Fixture I");

            // excluding is a link: with no history here nothing is placed, so the address stands in for the click
            page.navigate(address + "&exclude=980021");
            page.locator("#planner-excluded a").click();
            page.locator("#planner-placed").waitFor();
            assertThat(page.url()).doesNotContain("exclude=980021").contains("pilots=4", "nojumpy=1");
        }
        assertThat(errors).isEmpty();
    }
}
