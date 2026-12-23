package com.eveassist.industry.internal.analysis.web;

import static org.assertj.core.api.Assertions.assertThat;

import com.eveassist.IntegrationTest;
import com.eveassist.esi.MarketHistoryDay;
import com.eveassist.identity.internal.TestSignIn;
import com.eveassist.market.internal.MarketHistoryRepository;
import com.eveassist.market.internal.MarketPriceRepository;
import com.eveassist.market.internal.SnapshotPrice;
import com.eveassist.market.internal.TradeHub;
import com.microsoft.playwright.Browser;
import com.microsoft.playwright.BrowserContext;
import com.microsoft.playwright.Page;
import com.microsoft.playwright.Playwright;
import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import java.util.stream.Collectors;
import java.util.stream.Stream;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.context.annotation.Import;
import org.springframework.jdbc.core.simple.JdbcClient;

/** An analysis in a real browser: choose a group, set it up, run it, and what the page does by script. */
@Import(TestSignIn.class)
class AnalysisBrowserIT extends IntegrationTest {

    private static Playwright playwright;
    private static Browser browser;

    @LocalServerPort
    int port;

    @Autowired
    MarketPriceRepository snapshot;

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

    @Autowired
    MarketHistoryRepository history;

    @Autowired
    JdbcClient jdbc;

    @BeforeEach
    void openANewAnalysis() {
        for (var table : new String[] {"market_history", "market_history_fetch"}) {
            jdbc.sql("DELETE FROM " + table + " WHERE region_id = :region").param("region", TradeHub.JITA.regionId()).update();
        }
        snapshot.replace(TradeHub.JITA.regionId(), Stream.of(TRITANIUM, PILOTS_MINERAL, COMPONENT, HAULER).collect(
                Collectors.toMap(type -> type, type -> new SnapshotPrice(new BigDecimal(type.equals(HAULER) ? "5000" : "10"),
                        BigDecimal.ONE))), Instant.parse("2026-11-29T12:00:00Z"));
        context = browser.newContext();
        page = context.newPage();
        page.onPageError(pageErrors::add);
        page.navigate(url("/test-sign-in?sub=" + newSub()));
        page.navigate(url("/analyses"));
        page.fill("#new-analysis-name", "Goods");
        page.click("#create-analysis");
        page.locator("#groups-section").waitFor();
    }

    @AfterEach
    void close() {
        context.close();
        assertThat(pageErrors).isEmpty();
    }

    private String url(String path) {
        return "http://localhost:" + port + path;
    }

    /** The groups section is closed once something is chosen, so it is opened first. */
    private void checkGroup4() {
        if (!(Boolean) page.locator("#groups-section").evaluate("details => details.open")) {
            page.click("#groups-section > summary");
        }
        page.check("#branch-4");
    }

    private void saveGroup2() {
        page.check("#branch-2");
        page.click("#save-settings");
        page.locator("#analysis-done").waitFor();
    }

    /** Run with the settings not saved asks first, as Cost it does on a project, and its answers do what they say (the developer, 2026-12-06). */
    @Test
    void runWithNothingUnsavedDoesNotAsk() {
        saveGroup2();

        page.waitForNavigation(() -> page.click("#run-analysis"));

        assertThat(page.locator("#unsaved-dialog[open]").count()).isZero();
        assertThat(page.locator("#result-table").count()).isEqualTo(1);
    }

    @Test
    void runWithUnsavedSettingsAsksAndCancelChangesNothing() {
        saveGroup2();
        checkGroup4();

        page.click("#run-analysis");

        assertThat(page.locator("#unsaved-dialog[open]").count()).isEqualTo(1);
        page.click("#unsaved-dialog [data-close-dialog]");
        assertThat(page.locator("#unsaved-dialog[open]").count()).isZero();
        assertThat(page.locator("#branch-4").isChecked()).isTrue();
        assertThat(page.locator("[data-unsaved-note]").isVisible()).isTrue();
    }

    @Test
    void saveAllAndRunKeepsTheSettingsAndRunsThem() {
        saveGroup2();
        checkGroup4();

        page.click("#run-analysis");
        page.waitForNavigation(() -> page.click("#unsaved-save"));

        assertThat(page.textContent("#chosen-groups")).contains("Test Goods", "Other Goods");
        assertThat(page.locator("form[data-dirty]").count()).isZero();
        assertThat(page.locator("#result-table").count()).isEqualTo(1);
    }

    @Test
    void runWithTheSavedSettingsLeavesTheChangesOut() {
        saveGroup2();
        checkGroup4();

        page.click("#run-analysis");
        page.waitForNavigation(() -> page.click("#unsaved-proceed"));

        assertThat(page.textContent("#chosen-groups")).contains("Test Goods").doesNotContain("Other Goods");
        assertThat(page.locator("#result-table").count()).isEqualTo(1);
    }

    @Test
    void aGroupIsChosenSavedAndRunAndTheBreadcrumbLeadsBack() {
        page.check("#branch-2");
        assertThat(page.locator("[data-unsaved-note]").isVisible()).isTrue();
        page.click("#save-settings");
        page.locator("#analysis-done").waitFor();
        assertThat(page.textContent("#chosen-groups")).contains("Test Goods");

        page.click("#run-analysis");
        page.locator("#result-table").waitFor();

        assertThat(page.locator("#result-table tbody tr[data-expand]").count()).isEqualTo(2);
        assertThat(page.textContent("#result-table tbody tr[data-expand] >> nth=0")).contains("Test Hauler");
        // the item's row opens on why its figures are what they are, loaded the first time, and closes again
        page.click("#item-1001");
        page.locator("#why-body-1001 #market-check").waitFor();
        assertThat(page.locator("#why-1001").isVisible()).isTrue();
        assertThat(page.locator("#item-1001 .chevron[data-open]").count()).isEqualTo(1);
        page.click("#item-1001");
        assertThat(page.locator("#why-1001").isVisible()).isFalse();
        page.click("#to-analyses");
        page.locator("#analysis-name, table a").first().waitFor();
        assertThat(page.url()).endsWith("/analyses");
    }

    /** documentation/mockups/analysis-market-first.html, A and C with C the default (the developer, 2026-12-04). */
    @Test
    void anOpenedItemShowsItsMarketAndItsBuildOnlyWhenAskedOrChosenAndTheBrowserKeepsTheChoice() {
        page.check("#branch-2");
        page.click("#save-settings");
        page.locator("#analysis-done").waitFor();
        page.click("#run-analysis");
        page.locator("#result-table").waitFor();
        var market = page.locator("#why-body-1001 #market-check");
        var build = page.locator("#why-body-1001 .analysis-build");
        var link = page.locator("#why-body-1001 [data-toggle-build]");

        // nothing kept: Market, with a link to the item's build
        page.click("#item-1001");
        market.waitFor();
        assertThat(page.locator("[data-open-shows=market]").getAttribute("aria-pressed")).isEqualTo("true");
        assertThat(build.isVisible()).isFalse();
        link.click();
        assertThat(build.isVisible()).isTrue();
        assertThat(link.textContent()).contains("Hide how it is built");
        link.click();
        assertThat(build.isVisible()).isFalse();

        // Build: the market is gone, and so is the link
        page.click("[data-open-shows=build]");
        assertThat(market.isVisible()).isFalse();
        assertThat(build.isVisible()).isTrue();
        assertThat(link.isVisible()).isFalse();

        // the browser keeps it for the next load
        page.reload();
        page.click("#item-1001");
        build.waitFor();
        assertThat(market.isVisible()).isFalse();
        assertThat(page.locator("[data-open-shows=build]").getAttribute("aria-pressed")).isEqualTo("true");

        page.click("[data-open-shows=both]");
        assertThat(market.isVisible()).isTrue();
        assertThat(build.isVisible()).isTrue();
        assertThat(link.isVisible()).isFalse();
    }

    /** Option C of the ways to choose items to build (the developer, 2026-12-04): documentation/requirements/market-analysis.md. */
    @Test
    void theStarMarksAnItemWithoutOpeningItsRowAndMarkedOnlyListsTheMarkedItems() {
        page.check("#branch-2");
        page.click("#save-settings");
        page.locator("#analysis-done").waitFor();
        page.click("#run-analysis");
        page.locator("#result-table").waitFor();
        assertThat(page.textContent("#panel-marked-count")).isEqualTo("0");

        page.click("#mark-1001");

        page.waitForFunction("() => document.querySelector('#mark-1001').textContent.trim() === '★'");
        assertThat(page.getAttribute("#mark-1001", "aria-pressed")).isEqualTo("true");
        assertThat(page.textContent("#panel-marked-count")).isEqualTo("1");
        // the star's click stays with the star: the row did not open
        assertThat(page.locator("#why-1001").isVisible()).isFalse();

        // kept: a new load shows it
        page.reload();
        assertThat(page.textContent("#mark-1001").trim()).isEqualTo("★");

        page.check("#filter-marked");
        page.waitForFunction("() => document.querySelectorAll('#result-table tbody tr[data-expand]').length === 1");
        assertThat(page.textContent("#result-table tbody tr[data-expand]")).contains("Test Hauler");

        // taken off again
        page.click("#mark-1001");
        page.waitForFunction("() => document.querySelector('#mark-1001').textContent.trim() === '☆'");
        assertThat(page.textContent("#panel-marked-count")).isEqualTo("0");
    }

    /** B opening A of documentation/mockups/analysis-start-project.html (the developer, 2026-12-06). */
    @Test
    void theBarOffersAProjectFromTheMarkedItemsAndTheDialogStartsItAtTheQuantityTyped() {
        page.check("#branch-2");
        page.click("#save-settings");
        page.locator("#analysis-done").waitFor();
        page.click("#run-analysis");
        page.locator("#result-table").waitFor();
        assertThat(page.locator("#start-bar").isVisible()).as("nothing is marked").isFalse();

        page.click("#mark-1001");
        page.locator("#start-bar").waitFor();
        assertThat(page.textContent("#start-count")).isEqualTo("1");
        assertThat(page.locator("#start-dialog[open]").count()).isZero();

        page.click("#start-project");
        page.locator("#start-dialog[open]").waitFor();
        assertThat(page.textContent("#start-items")).contains("Test Hauler");
        // cancelling closes it and starts nothing
        page.click("#start-cancel");
        assertThat(page.locator("#start-dialog[open]").count()).as("the dialog fades out, so its open attribute says it is closed").isZero();

        page.click("#start-project");
        page.locator("#start-dialog[open]").waitFor();
        page.fill("input[name=quantity-1001]", "3");
        page.fill("#start-name", "Haulers for Bob");
        page.click("#start-confirm");
        page.waitForURL(java.util.regex.Pattern.compile(".*/projects/[0-9a-f-]{36}"));
        assertThat(page.textContent("body")).contains("Haulers for Bob");
    }

    /** A quantity of 0 leaves an item out, and the dialog shows it as it is typed (the developer, 2026-12-08). */
    @Test
    void aQuantityOfZeroDimsTheRowAndTheButtonCountsWhatIsLeft() {
        saveGroup2();
        page.click("#run-analysis");
        page.locator("#result-table").waitFor();
        page.click("#mark-1001");
        page.locator("#start-bar").waitFor();
        page.click("#mark-1002");
        page.waitForFunction("() => document.querySelector('#start-count').textContent === '2'");
        page.click("#start-project");
        page.locator("#start-dialog[open]").waitFor();
        var confirm = page.locator("#start-confirm");
        var hauler = page.locator("#start-items tr", new Page.LocatorOptions().setHas(page.locator("input[name=quantity-1001]")));
        assertThat(confirm.textContent()).isEqualTo("Create and cost 2 items");

        page.fill("input[name=quantity-1001]", "0");

        assertThat(hauler.getAttribute("data-left-out")).isNotNull();
        assertThat(hauler.locator("td").first().evaluate("cell => getComputedStyle(cell).opacity")).isEqualTo("0.45");
        assertThat(confirm.textContent()).isEqualTo("Create and cost 1 item");
        assertThat(confirm.isEnabled()).isTrue();

        // an emptied box is not a 0: the browser asks for a value when the form is sent
        page.fill("input[name=quantity-1001]", "");
        assertThat(hauler.getAttribute("data-left-out")).isNull();
        assertThat(confirm.textContent()).isEqualTo("Create and cost 2 items");

        page.fill("input[name=quantity-1001]", "0");
        page.fill("input[name=quantity-1002]", "0");
        assertThat(confirm.textContent()).isEqualTo("Create and cost");
        assertThat(confirm.isDisabled()).isTrue();

        page.fill("input[name=quantity-1002]", "2");
        page.click("#start-confirm");
        page.waitForURL(java.util.regex.Pattern.compile(".*/projects/[0-9a-f-]{36}"));
        assertThat(page.textContent("body")).contains("Test Component").doesNotContain("Test Hauler");
    }

    @Test
    void choosingASellingBasisFillsInItsFeesAndTheyCanBeOverwritten() {
        page.click("#costing-section > summary");
        assertThat(page.inputValue("input[name=salesTaxPercent]")).isEqualTo("3.375");

        page.selectOption("#selling", "CONTRACT");
        page.waitForFunction("() => document.querySelector('input[name=flatFee]').value === '10000'");

        assertThat(page.inputValue("input[name=salesTaxPercent]")).isEqualTo("0");
        assertThat(page.inputValue("input[name=brokerFeePercent]")).isEqualTo("0");
        page.fill("input[name=flatFee]", "123");
        page.click("#save-settings");
        page.locator("#analysis-done").waitFor();
        // a section the user opened stays open after the save
        assertThat(page.locator("#selling").isVisible()).isTrue();
        assertThat(page.inputValue("input[name=flatFee]")).isEqualTo("123");
        assertThat(page.inputValue("#selling")).isEqualTo("CONTRACT");

        page.selectOption("#selling", "SELL_ORDER");
        page.waitForFunction("() => document.querySelector('input[name=brokerFeePercent]').value === '1.5'");
        assertThat(page.inputValue("input[name=flatFee]")).isEqualTo("0");
        // the swapped boxes are part of the form: what is saved is what they show
        page.click("#save-settings");
        page.locator("#analysis-done").waitFor();
        assertThat(page.locator("input[name=brokerFeePercent]").count()).isEqualTo(1);
        assertThat(page.inputValue("input[name=brokerFeePercent]")).isEqualTo("1.5");
    }

    @Test
    void runningWithUnsavedSettingsAsksFirst() {
        page.check("#branch-2");

        page.click("#run-analysis");

        assertThat(page.locator("#unsaved-dialog[open]").count()).isEqualTo(1);
        assertThat(page.textContent("#unsaved-dialog")).contains("unsaved");
        assertThat(page.locator("#analysis-ran").count()).isZero();
    }

    @Test
    void aRowCountsItsWarningsByCategoryOnOneLineAndListsThemWhenItOpens() {
        // option C of documentation/mockups/analysis-warnings.html (the developer, 2026-12-03), in a narrow window
        page.setViewportSize(700, 900);
        page.click("#inside-2 > summary");
        page.check("#branch-1");
        page.click("#save-settings");
        page.locator("#analysis-done").waitFor();
        page.click("#run-analysis");
        var count = page.locator("#result-table [data-category]").first();
        count.waitFor();

        // a count says its warnings in its tooltip and stays on one line in its cell
        assertThat(count.getAttribute("title")).isNotBlank();
        assertThat(page.locator("#result-table td:has([data-category])").all()).isNotEmpty().allSatisfy(cell ->
                assertThat(cell.evaluate("cell => cell.scrollHeight <= cell.clientHeight + 1 && cell.scrollWidth <= cell.clientWidth + 1"))
                        .isEqualTo(true));
        // and the row that opens lists them in full
        var row = page.locator("#result-table tr[data-expand]:has([data-category])").first();
        var id = row.getAttribute("data-expand");
        row.click();
        assertThat(page.locator("#" + id + " ul li").first().textContent()).contains(count.getAttribute("title").split(" · ")[0]);
    }

    @Test
    void aFilterAppliesAtOnceWithoutLoadingThePageAndIsStillThereAfterwards() {
        // the hauler traded on one day, which the default of 10 days hides; the component has no history yet
        history.store(TradeHub.JITA.regionId(), HAULER, List.of(new MarketHistoryDay(LocalDate.parse("2026-11-28"),
                BigDecimal.TEN, BigDecimal.TEN, BigDecimal.TEN, 1, 1)), List.of(), Instant.parse("2026-11-29T12:00:00Z"));
        page.check("#branch-2");
        page.click("#save-settings");
        page.locator("#analysis-done").waitFor();
        page.click("#run-analysis");
        page.locator("#result-table").waitFor();
        assertThat(page.locator("#result-table tbody tr[data-expand]").count()).isEqualTo(1);
        page.evaluate("() => window.notReloaded = true");

        // none lacks a margin, so this box hides nothing
        page.uncheck("input[name=includeNoMargin]");
        page.fill("input[name=minDaysTraded]", "1");
        // past the days box's own delay, so that what follows can only be sent by the ISK box; its ISK still hides
        page.waitForTimeout(3000);
        assertThat(page.locator("#result-table tbody tr[data-expand]").count()).isEqualTo(1);
        // the box still has the focus: it was the pause that sent it
        assertThat(jdbc.sql("SELECT min_days_traded FROM analysis WHERE public_id = :id")
                .param("id", UUID.fromString(page.url().substring(page.url().lastIndexOf('/') + 1).split("[?#]")[0]))
                .query(Integer.class).single()).isEqualTo(1);
        page.fill("input[name=minIskPerDay]", "0");
        page.waitForFunction("() => document.querySelectorAll('#result-table tbody tr[data-expand]').length === 2");

        assertThat(page.evaluate("() => window.notReloaded")).isEqualTo(true);
        assertThat(page.locator("#result-list").count()).isEqualTo(1);
        assertThat(page.inputValue("input[name=minIskPerDay]")).isEqualTo("0");
        // the list can be drawn before the last change is stored
        page.waitForFunction("() => !document.querySelector('.htmx-request')");
        page.waitForTimeout(500);
        page.reload();
        page.locator("#filter-form").waitFor();
        assertThat(page.inputValue("input[name=minDaysTraded]")).isEqualTo("1");
        assertThat(page.inputValue("input[name=minIskPerDay]")).isEqualTo("0");
        assertThat(page.isChecked("input[name=includeNoMargin]")).isFalse();
        assertThat(page.locator("#result-table tbody tr[data-expand]").count()).isEqualTo(2);
    }

    /** The panel beside the list (option C of documentation/mockups/analysis-filtering.html, the developer, 2026-12-03). */
    @Test
    void thePanelFiltersTheListWithoutLoadingThePageAndClearsAgain() {
        page.check("#branch-2");
        page.click("#save-settings");
        page.locator("#analysis-done").waitFor();
        page.click("#run-analysis");
        page.locator("#result-table").waitFor();
        page.uncheck("input[name=includeNoMargin]");
        page.fill("input[name=minIskPerDay]", "0");
        page.fill("input[name=minDaysTraded]", "0");
        page.waitForFunction("() => document.querySelectorAll('#result-table tbody tr[data-expand]').length === 2");
        page.evaluate("() => window.notReloaded = true");

        // a part of the name, applied after the pause; the box keeps its text and the focus
        page.locator("#filter-name").pressSequentially("haul");
        page.waitForFunction("() => document.querySelectorAll('#result-table tbody tr[data-expand]').length === 1");
        assertThat(page.textContent("#result-table tbody tr[data-expand]")).contains("Test Hauler");
        assertThat(page.inputValue("#filter-name")).isEqualTo("haul");
        assertThat(page.evaluate("() => document.activeElement.id")).isEqualTo("filter-name");
        assertThat(page.textContent("#result-not-matching")).contains("1 not matching");

        // cleared, both are back, and the page never loaded again
        page.click("#panel-clear");
        page.waitForFunction("() => document.querySelectorAll('#result-table tbody tr[data-expand]').length === 2");
        assertThat(page.inputValue("#filter-name")).isEmpty();

        // a group of the result, ticked, keeps what is under it: the panel says how many
        var group = page.locator("#panel-groups input[name=group]").first();
        assertThat(page.textContent("#panel-groups li")).contains("2");
        group.check();
        page.waitForFunction("() => !document.querySelector('.htmx-request')");
        assertThat(page.locator("#result-table tbody tr[data-expand]").count()).isEqualTo(2);
        assertThat(page.evaluate("() => window.notReloaded")).isEqualTo(true);
    }

    /** Option B as a second layout of the same filters, chosen by a switch and kept in the browser (the developer, 2026-12-03). */
    @Test
    void theFiltersCanBeChipsAboveTheListWhichTakeOverWhatWasChosenAndStayChosenAfterALoad() {
        page.check("#branch-2");
        page.click("#save-settings");
        page.locator("#analysis-done").waitFor();
        page.click("#run-analysis");
        page.locator("#result-table").waitFor();
        page.uncheck("input[name=includeNoMargin]");
        page.fill("input[name=minIskPerDay]", "0");
        page.fill("input[name=minDaysTraded]", "0");
        page.waitForFunction("() => document.querySelectorAll('#result-table tbody tr[data-expand]').length === 2");
        page.locator("#filter-name").pressSequentially("haul");
        page.waitForFunction("() => document.querySelectorAll('#result-table tbody tr[data-expand]').length === 1");

        page.click("[data-filter-layout=top]");

        // the chips take over the name, and the panel beside the list is off, so nothing is sent twice
        assertThat(page.locator("#result-chips").isVisible()).isTrue();
        assertThat(page.locator("#result-panel").isVisible()).isFalse();
        assertThat(page.inputValue("#filter-name-top")).isEqualTo("haul");
        assertThat(page.evaluate("() => document.querySelector('#result-panel').disabled")).isEqualTo(true);

        // a group's chip filters at once, as one choice
        page.fill("#filter-name-top", "");
        page.press("#filter-name-top", "Enter");
        page.waitForFunction("() => document.querySelectorAll('#result-table tbody tr[data-expand]').length === 2");
        page.locator("#result-chips label:has(input[name=group])").first().click();
        page.waitForFunction("() => !document.querySelector('.htmx-request')");
        var id = UUID.fromString(page.url().substring(page.url().lastIndexOf('/') + 1).split("[?#]")[0]);
        assertThat(jdbc.sql("SELECT cardinality(filter_groups) FROM analysis WHERE public_id = :id").param("id", id).query(Integer.class).single())
                .isEqualTo(1);

        // the layout is kept in this browser, and what is chosen with the analysis
        page.reload();
        page.locator("#result-table").waitFor();
        assertThat(page.locator("#result-chips").isVisible()).isTrue();
        assertThat(page.locator("#result-chips input[name=group]:checked").count()).isEqualTo(1);
    }

    /**
     * The developer pressed Enter after typing in the name filter and was told "That did not work" (2026-12-04): Enter sent
     * the form twice, and the first request, cancelled by the second, was taken for a failure.
     */
    @Test
    void enterInTheNameFilterAppliesItOnceAndSaysNoError() {
        page.check("#branch-2");
        page.click("#save-settings");
        page.locator("#analysis-done").waitFor();
        page.click("#run-analysis");
        page.locator("#result-table").waitFor();
        page.fill("input[name=minIskPerDay]", "0");
        page.fill("input[name=minDaysTraded]", "0");
        page.waitForFunction("() => document.querySelectorAll('#result-table tbody tr[data-expand]').length === 2");
        // the volume boxes' own pauses run out before the name is typed
        page.waitForTimeout(2500);
        page.waitForFunction("() => !document.querySelector('.htmx-request')");
        var sent = new java.util.concurrent.atomic.AtomicInteger();
        page.onRequest(request -> {
            // leaving the days box for the name box sends the days box's change, with no name yet: only the name's are counted
            if (request.url().endsWith("/filters") && String.valueOf(request.postData()).contains("name=haul")) {
                sent.incrementAndGet();
            }
        });

        page.locator("#filter-name").pressSequentially("haul");
        page.keyboard().press("Enter");
        page.waitForFunction("() => document.querySelectorAll('#result-table tbody tr[data-expand]').length === 1");

        // Enter sent it at once, as one request, and nothing failed
        assertThat(sent.get()).isEqualTo(1);
        page.waitForTimeout(500);
        assertThat(page.locator("#error-toast").isVisible()).isFalse();
    }
}
