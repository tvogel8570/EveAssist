package com.eveassist.watch.internal.background;

import static org.assertj.core.api.Assertions.assertThat;

import com.eveassist.IntegrationTest;
import com.eveassist.watch.WatchFixture;
import com.eveassist.esi.CharacterNotification;
import com.eveassist.esi.EsiResult;
import com.eveassist.identity.Viewer;
import com.eveassist.watch.internal.DestinationService;
import com.eveassist.watch.internal.RuleService;
import com.eveassist.watch.internal.WatchConsentService;
import com.sun.net.httpserver.HttpServer;
import java.io.IOException;
import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.CopyOnWriteArrayList;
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
    RuleService rules;
    @Autowired
    DestinationService destinations;
    @Autowired
    JdbcClient jdbc;

    private Viewer owner;
    private UUID character;
    private long eveId;
    private UUID destination;

    @BeforeEach
    void setUp() {
        jdbc.sql("DELETE FROM watch_consent").update();
        owner = viewerFor(newSub());
        eveId = WatchFixture.eveId();
        character = WatchFixture.character(jdbc, owner, eveId);
        consent.turnOn(owner, character);
        destination = destinations.createSlack(owner, "Corp Slack", "xoxb-test").id();
        rules.create(owner, character, WatchFixture.rule(destination));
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
        destinations.replaceToken(owner, destination, "xoxb-new");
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
