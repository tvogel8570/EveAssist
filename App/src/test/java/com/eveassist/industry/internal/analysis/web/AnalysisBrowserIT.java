package com.eveassist.industry.internal.analysis.web;

import static org.assertj.core.api.Assertions.assertThat;

import com.eveassist.IntegrationTest;
import com.eveassist.identity.internal.TestSignIn;
import com.eveassist.market.internal.MarketPriceRepository;
import com.eveassist.market.internal.SnapshotPrice;
import com.eveassist.market.internal.TradeHub;
import com.microsoft.playwright.Browser;
import com.microsoft.playwright.BrowserContext;
import com.microsoft.playwright.Page;
import com.microsoft.playwright.Playwright;
import java.math.BigDecimal;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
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

    @BeforeEach
    void openANewAnalysis() {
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

        assertThat(page.locator("#result-table tbody tr").count()).isEqualTo(2);
        assertThat(page.textContent("#result-table tbody tr >> nth=0")).contains("Test Hauler");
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
    void aWarningStaysInsideItsOutlineWhereTheTableIsTight() {
        page.setViewportSize(700, 900);
        page.click("#inside-2 > summary");
        page.check("#branch-1");
        page.click("#save-settings");
        page.locator("#analysis-done").waitFor();
        page.click("#run-analysis");
        page.locator("#result-table .badge").first().waitFor();

        assertThat(page.locator("#result-table .badge").all()).isNotEmpty().allSatisfy(badge ->
                assertThat(badge.evaluate("badge => badge.scrollHeight <= badge.clientHeight + 1")).isEqualTo(true));
    }

    @Test
    void aFilterAppliesAtOnceWithoutLoadingThePageAndIsStillThereAfterwards() {
        page.click("#inside-2 > summary");
        page.check("#branch-1");
        page.click("#save-settings");
        page.locator("#analysis-done").waitFor();
        page.click("#run-analysis");
        page.locator("#result-table").waitFor();
        page.evaluate("() => window.notReloaded = true");

        // no history has been read for these, so the volume filters leave them; none lacks a margin
        page.uncheck("input[name=includeNoMargin]");
        page.fill("input[name=minDaysTraded]", "3");
        page.locator("input[name=minIskPerDay]").focus();
        page.waitForFunction("() => document.querySelector('#filter-form') && !document.querySelector('.htmx-request')");
        page.waitForTimeout(500);

        assertThat(page.evaluate("() => window.notReloaded")).isEqualTo(true);
        assertThat(page.locator("#result-list").count()).isEqualTo(1);
        assertThat(page.locator("#result-table tbody tr").count()).isEqualTo(2);
        page.reload();
        page.locator("#filter-form").waitFor();
        assertThat(page.inputValue("input[name=minDaysTraded]")).isEqualTo("3");
        assertThat(page.isChecked("input[name=includeNoMargin]")).isFalse();
    }
}
