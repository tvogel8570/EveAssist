package com.eveassist.trading.internal;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.csrf;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.oidcLogin;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.eveassist.IntegrationTest;
import com.eveassist.esi.CharacterMarketOrder;
import com.eveassist.esi.WalletJournalEntry;
import com.eveassist.esi.WalletTransaction;
import com.eveassist.identity.Viewer;
import com.eveassist.trading.internal.background.OrderPoller;
import java.math.BigDecimal;
import java.time.Instant;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.ThreadLocalRandom;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.springframework.boot.test.system.CapturedOutput;
import org.springframework.boot.test.system.OutputCaptureExtension;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.request.RequestPostProcessor;

@AutoConfigureMockMvc
@ExtendWith(OutputCaptureExtension.class)
class MarketOrdersIT extends IntegrationTest {

    @Autowired
    MockMvc mvc;
    @Autowired
    JdbcClient jdbc;
    @Autowired
    OrderFetch fetch;
    @Autowired
    OrderPoller poller;
    @Autowired
    MarketOrdersService service;

    private String sub;
    private Viewer viewer;
    private UUID character;
    private long eveId;

    @BeforeEach
    void character() {
        // the poller reads every character that is switched on, so none is left over from another test
        jdbc.sql("DELETE FROM trading_consent").update();
        jdbc.sql("DELETE FROM spring_session").update();
        sub = newSub();
        viewer = viewerFor(sub);
        character = UUID.randomUUID();
        eveId = ThreadLocalRandom.current().nextLong(1_000_000_000L, 2_000_000_000L);
        jdbc.sql("""
                INSERT INTO character (public_id, owner_account_id, eve_character_id, name, owner_hash, scopes)
                VALUES (?, ?, ?, 'Trading Alt', 'hash',
                    '{esi-markets.read_character_orders.v1,esi-wallet.read_character_wallet.v1}')""")
                .params(character, viewer.accountId().value(), eveId).update();
        jdbc.sql("INSERT INTO account_feature (owner_account_id, feature) VALUES (?, 'MARKET_ORDERS')")
                .param(viewer.accountId().value()).update();
    }

    private static CharacterMarketOrder order(long id, String price, boolean corporation, String state) {
        return new CharacterMarketOrder(id, 34, 60003760L, 10000002, false, "region", new BigDecimal(price), 7, 10, null,
                null, 90, Instant.parse("2026-11-01T10:00:00Z"), corporation, state);
    }

    private void run() {
        assertThat(fetch.claim(character)).isTrue();
        fetch.run(character, eveId);
    }

    private List<String> orderStates() {
        return jdbc.sql("SELECT order_id || ' ' || state FROM character_order WHERE character_id = ? ORDER BY order_id")
                .param(character).query(String.class).list();
    }

    private int count(String table) {
        return jdbc.sql("SELECT count(*) FROM " + table + " WHERE character_id = ?").param(character)
                .query(Integer.class).single();
    }

    private RequestPostProcessor signedIn() {
        return oidcLogin().idToken(token -> token.subject(sub)).authorities(new SimpleGrantedAuthority("ROLE_USER"));
    }

    @Test
    void anOrderThatLeavesTheOpenListIsGoneUntilTheHistorySaysWhatHappened() {
        esi.openOrders.put(eveId, List.of(order(1, "5.00", false, null), order(2, "6.00", true, null)));
        run();
        assertThat(orderStates()).as("the corporation's order is left out").containsExactly("1 open");

        esi.openOrders.put(eveId, List.of());
        run();
        assertThat(orderStates()).containsExactly("1 gone");

        esi.orderHistory.put(eveId, List.of(order(1, "5.00", false, "cancelled")));
        run();
        assertThat(orderStates()).containsExactly("1 cancelled");

        // a list of open orders older than the history does not open it again
        esi.openOrders.put(eveId, List.of(order(1, "5.00", false, null)));
        run();
        assertThat(orderStates()).containsExactly("1 cancelled");
    }

    @Test
    void eachNewPriceIsRecordedOnce() {
        esi.openOrders.put(eveId, List.of(order(1, "5.00", false, null)));
        run();
        run();
        assertThat(count("character_order_price")).isEqualTo(1);

        esi.openOrders.put(eveId, List.of(order(1, "4.90", false, null)));
        run();
        assertThat(count("character_order_price")).isEqualTo(2);
    }

    @Test
    void walletRowsAccumulateAndOnlyTradingEntriesAreKept() {
        var at = Instant.parse("2026-11-01T10:00:00Z");
        esi.transactions.put(eveId, List.of(
                new WalletTransaction(10, at, 34, 60003760L, 5, BigDecimal.ONE, false, true, 1),
                new WalletTransaction(11, at, 34, 60003760L, 5, BigDecimal.ONE, false, false, 2)));
        esi.journal.put(eveId, List.of(
                new WalletJournalEntry(1, at, "brokers_fee", new BigDecimal("-3"), null, null, null),
                new WalletJournalEntry(2, at, "player_donation", new BigDecimal("100"), null, null, null)));
        run();

        esi.transactions.put(eveId, List.of());
        esi.journal.put(eveId, List.of());
        run();

        assertThat(count("character_wallet_transaction")).isEqualTo(1);
        assertThat(count("character_wallet_journal")).isEqualTo(1);
    }

    @Test
    void anAbsenceLongerThanEsiRemembersIsRecordedAsAGap() {
        run();
        assertThat(count("character_market_gap")).isZero();

        jdbc.sql("UPDATE character_fetch SET fetched_at = now() - interval '45 days' WHERE character_id = ?")
                .param(character).update();
        run();

        assertThat(jdbc.sql("SELECT kind FROM character_market_gap WHERE character_id = ?").param(character)
                .query(String.class).list()).as("45 days loses journal entries, not the 90 days of order history")
                .containsExactly("WALLET_JOURNAL");
    }

    @Test
    void thePollerReadsASwitchedOnCharacterOncePerCacheTime(CapturedOutput output) {
        poller.pollDue();
        assertThat(esi.ordersAsked).as("the switch is off").doesNotContain(eveId);

        service.setBackground(viewer, character, true);
        poller.pollDue();
        poller.pollDue();
        assertThat(esi.ordersAsked).containsExactly(eveId);
        assertThat(output.getOut())
                .containsOnlyOnce("Market orders: reading character Trading Alt (" + character + ") from ESI")
                .containsOnlyOnce("Market orders: finished character Trading Alt (" + character + ")");
    }

    private void session(long expiresInMillis) {
        var now = System.currentTimeMillis();
        jdbc.sql("""
                INSERT INTO spring_session (primary_id, session_id, creation_time, last_access_time, max_inactive_interval,
                    expiry_time, principal_name) VALUES (?, ?, ?, ?, 2592000, ?, ?)""")
                .params(UUID.randomUUID().toString(), UUID.randomUUID().toString(), now, now, now + expiresInMillis, sub)
                .update();
    }

    @Test
    void thePollerReadsASignedInAccountsCharactersWithTheSwitchOff() {
        session(60_000);

        poller.pollDue();
        poller.pollDue();

        assertThat(esi.ordersAsked).containsExactly(eveId);
    }

    @Test
    void anEndedSessionDoesNotKeepTheSwitchedOffCharacterRead() {
        session(-60_000);

        poller.pollDue();

        assertThat(esi.ordersAsked).isEmpty();
    }

    @Test
    void thePollerPausesForAnAccountNobodySignsInTo() {
        service.setBackground(viewer, character, true);
        jdbc.sql("UPDATE account SET last_signed_in_at = now() - interval '31 days' WHERE public_id = ?")
                .param(viewer.accountId().value()).update();

        poller.pollDue();

        assertThat(esi.ordersAsked).isEmpty();
    }

    @Test
    void thePollerStopsWhenTheFeatureIsTurnedOff() {
        service.setBackground(viewer, character, true);
        jdbc.sql("DELETE FROM account_feature WHERE owner_account_id = ?").param(viewer.accountId().value()).update();

        poller.pollDue();

        assertThat(esi.ordersAsked).isEmpty();
    }

    @Test
    void turningTheSwitchOffKeepsWhatWasCollected() {
        service.setBackground(viewer, character, true);
        esi.openOrders.put(eveId, List.of(order(1, "5.00", false, null)));
        poller.pollDue();

        service.setBackground(viewer, character, false);

        assertThat(count("trading_consent")).isZero();
        assertThat(count("character_order")).isEqualTo(1);
    }

    @Test
    void anotherAccountCannotSwitchTheCharacterOn() throws Exception {
        var other = newSub();
        viewerFor(other);

        mvc.perform(post("/market/background/" + character).param("on", "true").with(csrf())
                        .with(oidcLogin().idToken(token -> token.subject(other))
                                .authorities(new SimpleGrantedAuthority("ROLE_USER"))))
                .andExpect(status().isNotFound());
        assertThat(count("trading_consent")).isZero();
    }

    @Test
    void thePageShowsTheOpenOrdersAndEachCharactersState() throws Exception {
        esi.openOrders.put(eveId, List.of(order(1, "1234.50", false, null)));
        run();

        var page = mvc.perform(get("/market/status").with(signedIn())).andExpect(status().isOk()).andReturn()
                .getResponse().getContentAsString();

        assertThat(page).contains("Trading Alt", "Tritanium", "1,234.50", "7 / 10", "Jita IV - Moon 4", "Up to date")
                .doesNotContain("??");
        mvc.perform(get("/market").with(signedIn())).andExpect(status().isOk());
    }

    @Test
    void theExportHoldsTheCollectedRows() throws Exception {
        esi.openOrders.put(eveId, List.of(order(1, "5.00", false, null)));
        run();

        var export = mvc.perform(get("/account/export").with(signedIn())).andReturn().getResponse().getContentAsString();

        assertThat(export).contains("marketOrders", "Trading Alt");
    }
}
