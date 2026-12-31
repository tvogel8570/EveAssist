package com.eveassist.planetary.internal.web;

import static org.assertj.core.api.Assertions.assertThat;

import com.eveassist.IntegrationTest;
import com.eveassist.identity.internal.TestSignIn;
import com.microsoft.playwright.Browser;
import com.microsoft.playwright.Page;
import com.microsoft.playwright.Playwright;
import java.util.ArrayList;
import java.util.UUID;
import java.util.concurrent.ThreadLocalRandom;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.context.annotation.Import;
import org.springframework.jdbc.core.simple.JdbcClient;

/** Opening a character's row on the colonies page, in a real browser. */
@Import(TestSignIn.class)
class ColoniesBrowserIT extends IntegrationTest {

    @LocalServerPort
    int port;

    @Autowired
    JdbcClient jdbc;

    private String url(String path) {
        return "http://localhost:" + port + path;
    }

    private String tracked() {
        var sub = newSub();
        var account = viewerFor(sub).accountId().value();
        var character = UUID.randomUUID();
        jdbc.sql("INSERT INTO account_feature (owner_account_id, feature) VALUES (?, 'PLANETARY')").params(account)
                .update();
        jdbc.sql("""
                INSERT INTO character (public_id, owner_account_id, eve_character_id, name, owner_hash, scopes)
                VALUES (?, ?, ?, 'Sample Opener', 'hash', '{esi-planets.manage_planets.v1}')""")
                .params(character, account, ThreadLocalRandom.current().nextLong(1_000_000_000L, 2_000_000_000L))
                .update();
        jdbc.sql("""
                INSERT INTO planetary_fetch (character_id, account_id, next_read_at, list_read_at)
                VALUES (?, ?, now() + interval '1 hour', now())""").params(character, account).update();
        jdbc.sql("""
                INSERT INTO planetary_colony (character_id, planet_id, solar_system_id, planet_type, upgrade_level,
                    num_pins, last_update) VALUES (?, 40000001, 30000142, 'barren', 5, 3, now() - interval '2 days')""")
                .params(character).update();
        return sub;
    }

    @Test
    void aRowOpensAndClosesAndStaysOpenOverAReload() {
        var errors = new ArrayList<String>();
        try (var playwright = Playwright.create(); Browser browser = playwright.chromium().launch()) {
            Page page = browser.newPage();
            page.onPageError(errors::add);
            page.navigate(url("/test-sign-in?sub=" + tracked()));
            page.navigate(url("/planetary/colonies"));
            var row = page.locator("#colonies tr[data-expand]");
            var detail = page.locator("#colonies tr[id^='pilot-']");
            assertThat(detail.isHidden()).isTrue();

            row.click();
            assertThat(detail.isVisible()).isTrue();

            page.reload();
            assertThat(detail.isVisible()).isTrue();

            row.click();
            page.reload();
            assertThat(detail.isHidden()).isTrue();
        }
        assertThat(errors).isEmpty();
    }
}
