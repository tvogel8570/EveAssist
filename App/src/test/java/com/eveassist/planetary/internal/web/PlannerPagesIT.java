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

/** The system planner over the invented planets and chain of sde-fixture.sql. */
@AutoConfigureMockMvc
class PlannerPagesIT extends IntegrationTest {

    private static final int THE_FORGE = 10000002;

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

    private void store(int type, String price) {
        var isk = new BigDecimal(price);
        repository.store(THE_FORGE, new TypeId(type), List.of(),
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
    void plansTheSystemsPlanetsWithinTheLimit() throws Exception {
        store(980021, "10000");
        store(980022, "8000");
        store(980031, "100000");

        var page = page("/planetary/planner?system=30000142&pilots=7&planets=2");

        // five alloy colonies on the rock planet and five medium on the wet one; the third planet takes no extractor
        assertThat(page).contains("Fixture I", "Test Alloy", "Test Medium", "5 pilots", "10 of 14", "no PI",
                "Test Assembly").doesNotContain("??", "planner-bad-input", "planner-nothing-read");
    }

    @Test
    void saysSoWhenNoHistoryHasBeenReadOrTheSystemHasNoPlanets() throws Exception {
        assertThat(page("/planetary/planner?system=30000142")).contains("planner-nothing-read", "0 of 6")
                .doesNotContain("??");
        assertThat(page("/planetary/planner?system=30002187&pilots=2")).contains("0 of 12").doesNotContain("??");
    }

    @Test
    void offersTheSystemsFoundAsLinksThatKeepWhatWasEntered() throws Exception {
        assertThat(page("/planetary/planner?systemSearch=jit&pilots=3"))
                .contains("system=30000142&amp;pilots=3").doesNotContain("??");
        assertThat(page("/planetary/planner?systemSearch=nowhere")).contains("No system matches.");
    }

    @Test
    void refusesWhatIsOutOfRange() throws Exception {
        for (var bad : new String[] {"pilots=0", "pilots=101", "planets=7", "n=11", "limit=other", "rate=0",
                "rate=abc", "sales=101"}) {
            assertThat(page("/planetary/planner?system=30000142&" + bad)).as(bad).contains("planner-bad-input")
                    .doesNotContain("planner-placed");
        }
        assertThat(page("/planetary/planner?system=1")).contains("planner-bad-input");
        assertThat(page("/planetary/planner?system=abc")).contains("planner-bad-input");
    }

    @Test
    void isForSignedInPeople() throws Exception {
        mvc.perform(get("/planetary/planner")).andExpect(status().is3xxRedirection());
    }
}
