package com.eveassist.watch.internal.background;

import static org.assertj.core.api.Assertions.assertThat;

import com.eveassist.IntegrationTest;
import com.eveassist.esi.CharacterNotification;
import com.eveassist.esi.EsiResult;
import com.eveassist.identity.Viewer;
import com.eveassist.watch.internal.AlertType;
import com.eveassist.watch.internal.Ping;
import com.eveassist.watch.internal.RuleAdminService;
import com.eveassist.watch.internal.RuleRepository;
import com.eveassist.watch.internal.WatchConsentService;
import com.sun.net.httpserver.HttpServer;
import java.io.IOException;
import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.ThreadLocalRandom;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;

/** Queue to fake Slack: what is sent, what is kept, and when a rule stops. */
class WatchSenderIT extends IntegrationTest {

    private static final List<String> RECEIVED = new CopyOnWriteArrayList<>();
    private static volatile String answer = "{\"ok\":true}";
    private static final HttpServer SLACK = fakeSlack();

    private static HttpServer fakeSlack() {
        try {
            var server = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
            server.createContext("/api/chat.postMessage", exchange -> {
                RECEIVED.add(new String(exchange.getRequestBody().readAllBytes(), StandardCharsets.UTF_8));
                var body = answer.getBytes(StandardCharsets.UTF_8);
                exchange.getResponseHeaders().add("Content-Type", "application/json");
                exchange.sendResponseHeaders(200, body.length);
                exchange.getResponseBody().write(body);
                exchange.close();
            });
            server.start();
            return server;
        } catch (IOException e) {
            throw new IllegalStateException(e);
        }
    }

    @DynamicPropertySource
    static void slack(DynamicPropertyRegistry registry) {
        registry.add("eveassist.watch.slack-url", () -> "http://127.0.0.1:" + SLACK.getAddress().getPort() + "/api");
    }

    @Autowired
    WatchPoller poller;
    @Autowired
    WatchSender sender;
    @Autowired
    WatchConsentService consent;
    @Autowired
    RuleAdminService admins;
    @Autowired
    JdbcClient jdbc;

    private Viewer owner;
    private UUID character;
    private long eveId;

    @BeforeEach
    void setUp() {
        jdbc.sql("DELETE FROM watch_consent").update();
        owner = viewerFor(newSub());
        character = UUID.randomUUID();
        eveId = ThreadLocalRandom.current().nextLong(1_000_000_000L, 2_000_000_000L);
        jdbc.sql("""
                INSERT INTO character (public_id, owner_account_id, eve_character_id, name, owner_hash, scopes)
                VALUES (?, ?, ?, 'Watched Alt', 'hash', '{esi-characters.read_notifications.v1}')""")
                .params(character, owner.accountId().value(), eveId).update();
        consent.turnOn(owner, character);
        consent.saveSlackToken(owner, character, "xoxb-test");
        admins.create(viewerFor(newSub()), character, new RuleRepository.Settings(
                Set.of(AlertType.POCO_ATTACKED, AlertType.STRUCTURE_UNDER_ATTACK), Ping.EVERYONE, "#alerts", List.of()));
    }

    @BeforeEach
    void freshSlack() {
        RECEIVED.clear();
        answer = "{\"ok\":true}";
    }

    private void queue(long... ids) {
        var notifications = java.util.Arrays.stream(ids)
                .mapToObj(id -> new CharacterNotification(id, "OrbitalAttacked", 1000125L,
                        Instant.now().plusSeconds(60), "typeID: 2233\nshieldLevel: 0.5\n"))
                .toList();
        esi.notifications(eveId, EsiResult.updated(notifications, Instant.now().plusSeconds(600)));
        poller.pollDue();
    }

    private List<String> states() {
        return jdbc.sql("SELECT state FROM watch_delivery ORDER BY notification_id").query(String.class).list();
    }

    private void dueNow() {
        jdbc.sql("UPDATE watch_delivery SET next_attempt_at = now() - interval '1 second'").update();
    }

    @Test
    void sendsEachAlertOnceAndDropsItsText() {
        queue(11, 12);

        sender.sendDue();
        sender.sendDue();

        assertThat(RECEIVED).hasSize(2).allSatisfy(body -> assertThat(body)
                .contains("#alerts").contains("Customs office under attack").contains("shield 50.0%"));
        assertThat(states()).containsExactly("SENT", "SENT");
        assertThat(jdbc.sql("SELECT count(*) FROM watch_delivery WHERE body IS NOT NULL").query(Long.class).single())
                .isZero();
    }

    @Test
    void anAlertIsKeptUntilSlackAcceptsItAndOrderHolds() {
        queue(11, 12);
        answer = "{\"ok\":false,\"error\":\"channel_not_found\"}";

        sender.sendDue();
        sender.sendDue();

        assertThat(RECEIVED).hasSize(1); // the second waits behind the first, and the first waits for its retry
        assertThat(states()).containsExactly("WAITING", "WAITING");
        assertThat(jdbc.sql("SELECT last_error FROM watch_rule").query(String.class).single())
                .contains("channel_not_found");

        answer = "{\"ok\":true}";
        dueNow();
        sender.sendDue();

        assertThat(states()).containsExactly("SENT", "SENT");
        assertThat(jdbc.sql("SELECT count(*) FROM watch_rule WHERE failing_since IS NULL AND last_error IS NULL")
                .query(Long.class).single()).isEqualTo(1);
    }

    @Test
    void aRuleFailingForTwoHoursIsStoppedKeepsItsAlertsAndANewTokenStartsIt() {
        queue(11);
        answer = "{\"ok\":false,\"error\":\"invalid_auth\"}";
        sender.sendDue();
        jdbc.sql("UPDATE watch_rule SET failing_since = now() - interval '121 minutes'").update();
        dueNow();
        sender.sendDue();

        assertThat(jdbc.sql("SELECT state FROM watch_rule").query(String.class).single()).isEqualTo("STOPPED");
        dueNow();
        sender.sendDue();
        assertThat(RECEIVED).hasSize(2);
        assertThat(states()).containsExactly("WAITING");

        answer = "{\"ok\":true}";
        consent.saveSlackToken(owner, character, "xoxb-new");
        sender.sendDue();

        assertThat(states()).containsExactly("SENT");
    }

    @Test
    void anAlertSentLongAfterItsNotificationSaysItIsLate() {
        queue(11);
        jdbc.sql("UPDATE watch_delivery SET notified_at = now() - interval '31 minutes'").update();

        sender.sendDue();

        assertThat(RECEIVED.getFirst()).contains("(late)");
    }
}
