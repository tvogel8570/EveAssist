package com.eveassist.planetary.internal.web;

import static org.assertj.core.api.Assertions.assertThat;

import com.eveassist.IntegrationTest;
import com.eveassist.identity.internal.TestSignIn;
import com.eveassist.market.internal.MarketHistoryRepository;
import com.eveassist.market.internal.MonthSummary;
import com.eveassist.sde.TypeId;
import com.microsoft.playwright.Browser;
import com.microsoft.playwright.BrowserContext;
import com.microsoft.playwright.Page;
import com.microsoft.playwright.Playwright;
import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.context.annotation.Import;
import org.springframework.jdbc.core.simple.JdbcClient;

/** Sorting the ranking by clicking a header, in a real browser. Most products of the fixture have no figures here. */
@Import(TestSignIn.class)
class PlanetaryRankingSortBrowserIT extends IntegrationTest {

    private static final int THE_FORGE = 10000002;
    private static final int ISK_PER_P1 = 4;

    private static Playwright playwright;
    private static Browser browser;

    @LocalServerPort
    int port;

    @Autowired
    MarketHistoryRepository repository;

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
    void openTheRanking() {
        for (var table : new String[] {"market_history", "market_history_month", "market_history_fetch"}) {
            jdbc.sql("DELETE FROM " + table + " WHERE region_id = :region").param("region", THE_FORGE).update();
        }
        store(new TypeId(980021), "10000");
        store(new TypeId(980031), "100000");
        context = browser.newContext();
        page = context.newPage();
        page.onPageError(pageErrors::add);
        page.navigate(url("/test-sign-in?sub=" + newSub()));
        page.navigate(url("/planetary"));
    }

    @AfterEach
    void close() {
        context.close();
        assertThat(pageErrors).isEmpty();
    }

    private void store(TypeId type, String price) {
        var isk = new BigDecimal(price);
        repository.store(THE_FORGE, type, List.of(),
                List.of(new MonthSummary(LocalDate.parse("2026-11-01"), 10, 1, isk, isk, isk, 1)),
                Instant.parse("2026-12-02T12:00:00Z"));
    }

    private String url(String path) {
        return "http://localhost:" + port + path;
    }

    private void sortByIskPerP1() {
        page.locator("#planetary-ranking th button", new Page.LocatorOptions().setHasText("ISK per P1")).click();
    }

    private List<String> column() {
        return page.locator("#planetary-ranking tbody tr td:nth-child(" + ISK_PER_P1 + ")").allTextContents().stream()
                .map(String::strip).toList();
    }

    @Test
    void sortsByTheNumberAndKeepsProductsWithoutOneLastEitherWay() {
        var original = column();
        assertThat(original).startsWith("834", "572", "");

        sortByIskPerP1();
        assertThat(column()).startsWith("572", "834", "");

        sortByIskPerP1();
        assertThat(column()).startsWith("834", "572", "");

        sortByIskPerP1();
        assertThat(column()).isEqualTo(original);
    }

    @Test
    void everyColumnFitsTheWindowWithNamesAndFiguresAsLongAsTheRealOnes() {
        page.setViewportSize(1280, 700);
        page.evaluate("""
                () => {
                  const row = document.querySelector('#planetary-ranking tbody tr');
                  row.cells[1].querySelector('span').textContent = 'Self-Harmonizing Power Core';
                  ['915', '861', '1,094', '12%', '-13.3%', '+22.9%', '1,234,567']
                      .forEach((shown, index) => row.cells[3 + index].textContent = shown);
                }""");

        var overflow = (Number) page.evaluate("() => { const table = document.querySelector('#planetary-ranking');"
                + " return table.scrollWidth - table.parentElement.clientWidth; }");
        assertThat(overflow.intValue()).isLessThanOrEqualTo(0);
    }
}
