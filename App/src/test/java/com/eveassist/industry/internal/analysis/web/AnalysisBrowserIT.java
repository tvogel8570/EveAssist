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
        page.locator("#why-body-1001", new com.microsoft.playwright.Page.LocatorOptions().setHasText("Cost of the runs")).waitFor();
        assertThat(page.locator("#why-1001").isVisible()).isTrue();
        assertThat(page.locator("#item-1001 .chevron[data-open]").count()).isEqualTo(1);
        page.click("#item-1001");
        assertThat(page.locator("#why-1001").isVisible()).isFalse();
        page.click("#to-analyses");
        page.locator("#analysis-name, table a").first().waitFor();
        assertThat(page.url()).endsWith("/analyses");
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
        var asked = new ArrayList<String>();
        page.onDialog(dialog -> {
            asked.add(dialog.message());
            dialog.dismiss();
        });
        page.check("#branch-2");

        page.click("#run-analysis");

        assertThat(asked).singleElement().asString().contains("unsaved");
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
}
