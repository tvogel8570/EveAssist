package com.eveassist.planetary.internal.web;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.oidcLogin;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.eveassist.IntegrationTest;
import com.eveassist.market.internal.MarketHistoryRepository;
import com.eveassist.market.internal.MonthSummary;
import com.eveassist.sde.TypeId;
import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.util.List;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.test.web.servlet.MockMvc;

/** The planetary industry page over the invented chain of sde-fixture.sql. */
@AutoConfigureMockMvc
class PlanetaryPagesIT extends IntegrationTest {

    private static final int THE_FORGE = 10000002;
    private static final TypeId ALLOY = new TypeId(980021);
    private static final TypeId ASSEMBLY = new TypeId(980031);

    @Autowired
    MockMvc mvc;

    @Autowired
    MarketHistoryRepository repository;

    @Autowired
    JdbcClient jdbc;

    @BeforeEach
    void emptyTheForge() {
        for (var table : new String[] {"market_history", "market_history_month", "market_history_fetch"}) {
            jdbc.sql("DELETE FROM " + table + " WHERE region_id = :region").param("region", THE_FORGE).update();
        }
    }

    private void store(TypeId type, String price) {
        var isk = new BigDecimal(price);
        repository.store(THE_FORGE, type, List.of(),
                List.of(new MonthSummary(LocalDate.parse("2026-11-01"), 10, 1, isk, isk, isk, 1)),
                Instant.parse("2026-12-02T12:00:00Z"));
    }

    private String page(String address) throws Exception {
        var sub = newSub();
        viewerFor(sub);
        return mvc.perform(get(address).with(oidcLogin().idToken(token -> token.subject(sub))
                        .authorities(new SimpleGrantedAuthority("ROLE_USER"))))
                .andExpect(status().isOk()).andReturn().getResponse().getContentAsString();
    }

    @Test
    void saysSoWhenNoHistoryHasBeenRead() throws Exception {
        assertThat(page("/planetary")).contains("planetary-nothing-read", "not read yet", "Test Alloy")
                .doesNotContain("??");
    }

    @Test
    void ranksTheProductsWithTheirPlanetsAndFigures() throws Exception {
        store(ALLOY, "10000");
        store(ASSEMBLY, "100000");

        var page = page("/planetary");

        assertThat(page).doesNotContain("planetary-nothing-read", "??");
        assertThat(page).contains("Test Rock", "needs a factory", "1 of 12 months", "572", "834");
        assertThat(page).contains("average of the last 15 days", "30 day change", "30 day slope");
        assertThat(page.indexOf("Test Assembly")).isLessThan(page.indexOf("Test Alloy"));
    }

    @Test
    void filtersByTierAndByWhereAProductCanBeMade() throws Exception {
        assertThat(page("/planetary?tier=2")).contains("Test Alloy", "Test Medium")
                .doesNotContain("Test Assembly", "Test Metal");
        assertThat(page("/planetary?made=factory")).contains("Test Assembly").doesNotContain("Test Alloy");
        assertThat(page("/planetary?made=980101")).contains("Test Alloy", "Test Metal")
                .doesNotContain("Test Medium", "Test Assembly");
        assertThat(page("/planetary?tier=4")).contains("planetary-none");
        assertThat(page("/planetary?tier=nonsense&made=99999999999999")).contains("Test Alloy", "Test Assembly");
    }

    @Test
    void refusesFeesThatAreNotPercentagesAndUsesTheUsualOnes() throws Exception {
        store(ALLOY, "10000");

        for (var bad : new String[] {"sales=abc", "sales=-1", "customs=101", "sales=60&broker=50"}) {
            assertThat(page("/planetary?" + bad)).as(bad).contains("planetary-bad-fees", "572");
        }
        // no fees at all: 10,000 over 16 units
        assertThat(page("/planetary?sales=0&broker=0&customs=0")).contains("625").doesNotContain("planetary-bad-fees");
    }

    @Test
    void isForSignedInPeople() throws Exception {
        mvc.perform(get("/planetary")).andExpect(status().is3xxRedirection());
    }
}
