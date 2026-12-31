package com.eveassist.planetary.internal.web;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.oidcLogin;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.csrf;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.eveassist.IntegrationTest;
import com.eveassist.planetary.internal.application.ColonyReadAsked;
import org.springframework.test.context.event.ApplicationEvents;
import org.springframework.test.context.event.RecordApplicationEvents;
import java.util.UUID;
import java.util.concurrent.ThreadLocalRandom;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.test.web.servlet.MockMvc;

/** The colonies page over the invented planets and chain of sde-fixture.sql. */
@AutoConfigureMockMvc
@RecordApplicationEvents
class ColoniesPageIT extends IntegrationTest {

    @Autowired
    MockMvc mvc;

    @Autowired
    JdbcClient jdbc;

    @Autowired
    ApplicationEvents events;

    private String page(String sub) throws Exception {
        return mvc.perform(get("/planetary/colonies").with(oidcLogin().idToken(token -> token.subject(sub))
                        .authorities(new SimpleGrantedAuthority("ROLE_USER"))))
                .andExpect(status().isOk()).andReturn().getResponse().getContentAsString()
                .replaceAll("<[^>]+>", " ").replaceAll("\\s+", " ");
    }

    /** An account that tracks colonies, with one character: a mining colony and one that only has factories. */
    private String tracked(String name) {
        var sub = newSub();
        var account = viewerFor(sub).accountId().value();
        var character = UUID.randomUUID();
        jdbc.sql("INSERT INTO account_feature (owner_account_id, feature) VALUES (?, 'PLANETARY')").params(account)
                .update();
        jdbc.sql("""
                INSERT INTO character (public_id, owner_account_id, eve_character_id, name, owner_hash, scopes)
                VALUES (?, ?, ?, ?, 'hash', '{esi-planets.manage_planets.v1}')""")
                .params(character, account, ThreadLocalRandom.current().nextLong(1_000_000_000L, 2_000_000_000L), name)
                .update();
        jdbc.sql("""
                INSERT INTO planetary_fetch (character_id, account_id, next_read_at, list_read_at)
                VALUES (?, ?, now() + interval '1 hour', now() - interval '1 hour')""")
                .params(character, account).update();
        for (long planet : new long[] {40000001L, 40000003L}) {
            jdbc.sql("""
                    INSERT INTO planetary_colony (character_id, planet_id, solar_system_id, planet_type, upgrade_level,
                        num_pins, last_update) VALUES (?, ?, 30000142, 'barren', 5, 3, now() - interval '2 days')""")
                    .params(character, planet).update();
        }
        jdbc.sql("""
                INSERT INTO planetary_pin (character_id, planet_id, pin_id, type_id, product_type_id, cycle_time,
                    qty_per_cycle, install_time, expiry_time)
                VALUES (?, 40000001, 1, 2848, 980001, 3600, 9897, now() - interval '1 day', now() + interval '3 days')""")
                .params(character).update();
        for (long pin = 2; pin <= 5; pin++) {
            jdbc.sql("""
                    INSERT INTO planetary_pin (character_id, planet_id, pin_id, type_id, schematic_id)
                    VALUES (?, 40000001, ?, 2473, 9801)""").params(character, pin).update();
        }
        jdbc.sql("""
                INSERT INTO planetary_pin (character_id, planet_id, pin_id, type_id, schematic_id, last_cycle_start)
                VALUES (?, 40000003, 6, 2474, 9811, '2025-02-09T09:06:00Z')""").params(character).update();
        return sub;
    }

    @Test
    void showsMiningAndFactoryColonies() throws Exception {
        var page = page(tracked("Sample Miner"));

        assertThat(page).contains("Sample Miner", "Fixture I ", "Test Raw Ore", "Test Metal × 4", "in 2 d 23 h",
                // one program of 9,897 an hour-long cycle gives 1,619,153, and four factories take 24,000 an hour
                "2.8 d", "of a 4.0 d program",
                "Fixture II", "no extractor", "Test Alloy × 1", "last cycled 2025-02-09", "2 d 0 h ago")
                .doesNotContain("??");
    }

    @Test
    void sumsEachCharacterUpInOneRow() throws Exception {
        var page = page(tracked("Sample Summed"));

        // soonest expiry, name, planets and the latest change, before the detail's own headings
        assertThat(page).contains("in 2 d 23 h Sample Summed 2 2 d 0 h ago");
    }

    /** The colony worked out as its program started, holding this much ore and 2,000 of what it is made into. */
    private String holding(String name, long ore) throws Exception {
        var sub = tracked(name);
        var character = characterOf(sub);
        jdbc.sql("""
                UPDATE planetary_colony SET last_update =
                    (SELECT install_time FROM planetary_pin WHERE character_id = ? AND pin_id = 1)
                WHERE character_id = ? AND planet_id = 40000001""").params(character, character).update();
        jdbc.sql("""
                INSERT INTO planetary_pin_content (character_id, planet_id, pin_id, type_id, amount)
                VALUES (?, 40000001, 2, 980001, ?), (?, 40000001, 3, 980011, 2000)""")
                .params(character, ore, character).update();
        return page(sub);
    }

    // four factories take 24,000 an hour, 2,880,000 over five days, and the program gives 1,619,153

    @Test
    void namesAResourceThatRunsOutBeforeTheRestartAndByHowMuch() throws Exception {
        assertThat(holding("Sample Short", 700_000)).contains("Test Raw Ore: 261,000");
    }

    @Test
    void saysNothingOfAResourceThereIsEnoughOf() throws Exception {
        assertThat(holding("Sample Stocked", 1_000_000)).contains("Sample Stocked").doesNotContain("Test Raw Ore: ");
    }

    @Test
    void visitingAsksForAFreshRead() throws Exception {
        var sub = tracked("Sample Visitor");

        page(sub);

        assertThat(jdbc.sql("""
                SELECT f.next_read_at <= now() FROM planetary_fetch f JOIN account a ON a.public_id = f.account_id
                WHERE a.keycloak_sub = ?""").param(sub).query(Boolean.class).single()).isTrue();
    }

    private UUID characterOf(String sub) {
        return jdbc.sql("""
                SELECT f.character_id FROM planetary_fetch f JOIN account a ON a.public_id = f.account_id
                WHERE a.keycloak_sub = ?""").param(sub).query(UUID.class).single();
    }

    private void refresh(String sub, UUID character) throws Exception {
        mvc.perform(post("/planetary/colonies/refresh").param("character", character.toString()).with(csrf())
                        .with(oidcLogin().idToken(token -> token.subject(sub))
                                .authorities(new SimpleGrantedAuthority("ROLE_USER"))))
                .andExpect(status().is3xxRedirection());
    }

    private boolean due(UUID character) {
        return jdbc.sql("SELECT next_read_at <= now() + interval '1 second' FROM planetary_fetch WHERE character_id = ?")
                .param(character).query(Boolean.class).single();
    }

    @Test
    void refreshAsksForTheViewersOwnCharacterAtOnce() throws Exception {
        var sub = tracked("Sample Refresher");
        var character = characterOf(sub);

        refresh(sub, character);

        assertThat(due(character)).isTrue();
        assertThat(events.stream(ColonyReadAsked.class)).hasSize(1);
    }

    @Test
    void refreshLeavesAnotherAccountsCharacterAlone() throws Exception {
        var other = characterOf(tracked("Sample Owner"));

        refresh(tracked("Sample Intruder"), other);

        assertThat(due(other)).isFalse();
        assertThat(events.stream(ColonyReadAsked.class)).isEmpty();
    }

    @Test
    void refreshWaitsOutEsisCacheTime() throws Exception {
        var sub = tracked("Sample Eager");
        var character = characterOf(sub);
        jdbc.sql("UPDATE planetary_fetch SET list_read_at = now() - interval '5 minutes' WHERE character_id = ?")
                .param(character).update();

        refresh(sub, character);

        assertThat(due(character)).isFalse();
        assertThat(events.stream(ColonyReadAsked.class)).isEmpty();
    }

    @Test
    void showsNoOtherAccountsColoniesAndSaysWhenTrackingIsOff() throws Exception {
        tracked("Sample Other");
        var sub = newSub();
        viewerFor(sub);

        assertThat(page(sub)).contains("Turn on Track colonies").doesNotContain("Sample Other", "Fixture I");
    }
}
