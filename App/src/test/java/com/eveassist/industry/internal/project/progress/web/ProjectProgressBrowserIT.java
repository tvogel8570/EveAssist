package com.eveassist.industry.internal.project.progress.web;

import static com.microsoft.playwright.assertions.PlaywrightAssertions.assertThat;
import static org.assertj.core.api.Assertions.assertThat;

import com.eveassist.IntegrationTest;
import com.eveassist.characters.Feature;
import com.eveassist.esi.CharacterAsset;
import com.eveassist.identity.internal.TestSignIn;
import com.eveassist.industry.ProjectId;
import com.eveassist.industry.internal.project.application.AddProjectProductCommand;
import com.eveassist.industry.internal.project.application.ProjectEditing;
import com.eveassist.industry.internal.project.application.ProjectRepository;
import com.eveassist.sde.TypeId;
import com.microsoft.playwright.Browser;
import com.microsoft.playwright.BrowserContext;
import com.microsoft.playwright.Page;
import com.microsoft.playwright.Playwright;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.ThreadLocalRandom;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.context.annotation.Import;
import org.springframework.jdbc.core.simple.JdbcClient;

/** The progress page: a read of the corporation's assets, linking a container in the dialog, and what then is left. */
@Import(TestSignIn.class)
class ProjectProgressBrowserIT extends IntegrationTest {

    private static final long STATION = 60003760L;
    private static final long OFFICE = 1_050_000_000_002L;
    private static final long BOX = 1_050_000_000_003L;
    private static final long OTHER_BOX = 1_050_000_000_004L;

    private static Playwright playwright;
    private static Browser browser;

    @LocalServerPort
    int port;

    @Autowired
    JdbcClient jdbc;

    @Autowired
    ProjectRepository projects;

    @Autowired
    ProjectEditing editing;

    private BrowserContext context;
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

    @AfterEach
    void close() {
        context.close();
        assertThat(pageErrors).isEmpty();
    }

    private String url(String path) {
        return "http://localhost:" + port + path;
    }

    private Page signedIn(String sub) {
        context = browser.newContext(new Browser.NewContextOptions().setViewportSize(1200, 900));
        var page = context.newPage();
        page.onPageError(pageErrors::add);
        page.navigate(url("/test-sign-in?sub=" + sub));
        return page;
    }

    /** A Director whose corporation has two containers, one of them holding some Tritanium. */
    private void corporationWithContainers(UUID account) {
        for (var feature : new Feature[] {Feature.INVENTORY, Feature.CORPORATION_ASSETS}) {
            jdbc.sql("INSERT INTO account_feature (owner_account_id, feature) VALUES (:owner, :feature) ON CONFLICT DO NOTHING")
                    .param("owner", account).param("feature", feature.name()).update();
        }
        var eveId = 2_000_000_000L + ThreadLocalRandom.current().nextInt(1_000_000_000);
        var corporation = 98_000_000L + ThreadLocalRandom.current().nextInt(1_000_000);
        jdbc.sql("""
                INSERT INTO character (public_id, owner_account_id, eve_character_id, name, owner_hash, scopes, state)
                VALUES (:id, :owner, :eve, 'The Director', 'hash', :scopes, 'ACTIVE')
                """)
                .param("id", UUID.randomUUID()).param("owner", account).param("eve", eveId)
                .param("scopes", new String[] {"esi-assets.read_assets.v1", "esi-universe.read_structures.v1",
                        "esi-assets.read_corporation_assets.v1", "esi-corporations.read_divisions.v1",
                        "esi-characters.read_corporation_roles.v1"})
                .update();
        esi.inCorporation(eveId, corporation, "Director");
        esi.corporationNamed(corporation, "Test Industries");
        esi.corporationAssetsOf(corporation, List.of(
                new CharacterAsset(OFFICE, 27, 1, STATION, "station", "OfficeFolder", true, null),
                new CharacterAsset(BOX, 3293, 1, OFFICE, "item", "CorpSAG2", true, null),
                new CharacterAsset(OTHER_BOX, 3293, 1, OFFICE, "item", "CorpSAG2", true, null),
                new CharacterAsset(1_050_000_000_005L, 34, 5, BOX, "item", "Unlocked", false, null)));
        esi.itemNamed(BOX, "Haulers");
        esi.itemNamed(OTHER_BOX, "Spares");

        // a second character, in a corporation where nobody is a Director: that corporation is read by nobody, and says nothing
        var memberId = eveId + 1;
        jdbc.sql("""
                INSERT INTO character (public_id, owner_account_id, eve_character_id, name, owner_hash, scopes, state)
                VALUES (:id, :owner, :eve, 'The Member', 'hash', :scopes, 'ACTIVE')
                """)
                .param("id", UUID.randomUUID()).param("owner", account).param("eve", memberId)
                .param("scopes", new String[] {"esi-characters.read_corporation_roles.v1"})
                .update();
        esi.inCorporation(memberId, corporation + 1_000_000);
        esi.corporationNamed(corporation + 1_000_000, "Just A Member Inc");
    }

    @Test
    void aContainerIsPickedInTheDialogAndItsContentsComeOffWhatIsLeft() {
        var sub = newSub();
        var viewer = viewerFor(sub);
        var page = signedIn(sub);
        corporationWithContainers(viewer.accountId().value());
        var project = projects.create(viewer, "Haulers", null);
        editing.addProduct(viewer, new AddProjectProductCommand(project, new TypeId(1001), 3,
                projects.find(viewer, project).orElseThrow().version()));
        var facility = UUID.randomUUID();
        jdbc.sql("INSERT INTO facility (public_id, owner_account_id, name, solar_system_id) VALUES (:id, :owner, 'Home', 30000142)")
                .param("id", facility).param("owner", viewer.accountId().value()).update();

        page.navigate(url("/projects/" + project.value()));
        page.click("#progress-link");
        // the read that opening the page queued ends, and the page stops asking for news
        assertThat(page.locator("#reading")).hasCount(0);
        assertThat(page.locator("#containers")).containsText("No container linked yet.");
        assertThat(page.locator("#assets-delay")).containsText("at most once an hour");
        assertThat(page.locator("#progress-34 td").nth(2)).hasText("0");
        assertThat(page.locator("#progress .alert")).hasCount(1);
        assertThat(page.locator("#progress .alert")).containsText("Test Hauler, Test Component");

        page.click("#open-link-dialog");
        assertThat(page.locator("#container-list [data-filter-row]:visible")).hasCount(2);
        page.waitForTimeout(500);
        page.screenshot(new Page.ScreenshotOptions().setPath(Path.of("target/progress-dialog.png")));
        page.locator("#container-filter").pressSequentially("haul");
        assertThat(page.locator("#container-list [data-filter-row]:visible")).hasCount(1);
        page.click("#container-list button:has-text('Haulers')");

        assertThat(page.locator("#facility-question")).containsText("Jita IV");
        page.click("#facility-question button[type=submit]");

        assertThat(page.locator("#facility-question")).hasCount(0);
        assertThat(page.locator("#containers")).containsText("Haulers");
        assertThat(page.locator("#progress-34 td").nth(2)).hasText("5");
        assertThat(jdbc.sql("SELECT location_id FROM facility WHERE public_id = :id").param("id", facility)
                .query(Long.class).single()).isEqualTo(STATION);
        page.screenshot(new Page.ScreenshotOptions().setPath(Path.of("target/progress-page.png")).setFullPage(true));

        page.click("#containers button[aria-label=Unlink]");
        assertThat(page.locator("#containers")).containsText("No container linked yet.");
        assertThat(page.locator("#progress-34 td").nth(2)).hasText("0");
    }

    @Test
    void anotherAccountsProgressPageIsNotFound() {
        var owner = viewerFor(newSub());
        ProjectId project = projects.create(owner, "Theirs", null);
        var page = signedIn(newSub());

        assertThat(page.navigate(url("/projects/" + project.value() + "/progress")).status()).isEqualTo(404);
        assertThat(page.request().get(url("/projects/" + project.value() + "/progress/status")).status()).isEqualTo(404);
    }
}
