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
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ThreadLocalRandom;
import java.util.stream.LongStream;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.jdbc.core.simple.JdbcClient;

class WatchPollerIT extends IntegrationTest {

    @Autowired
    WatchPoller poller;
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

    private static CharacterNotification note(long id, String type, Instant at) {
        return new CharacterNotification(id, type, 1000125L, at, "typeID: 2233\n");
    }

    private void esiHas(CharacterNotification... notifications) {
        esi.notifications(eveId, EsiResult.updated(List.of(notifications), Instant.now().plusSeconds(600)));
        jdbc.sql("UPDATE watch_character_state SET next_poll_at = now() - interval '1 second'").update();
    }

    private List<Long> queued() {
        return jdbc.sql("SELECT notification_id FROM watch_delivery ORDER BY notification_id").query(Long.class).list();
    }

    @Test
    void queuesMatchingNotificationsNewerThanTheRuleAndNotTheHistory() {
        var later = Instant.now().plus(1, ChronoUnit.MINUTES);
        esiHas(note(10, "OrbitalAttacked", Instant.now().minus(1, ChronoUnit.DAYS)), note(11, "OrbitalAttacked", later),
                note(12, "CorpAllBillMsg", later), note(13, "StructureUnderAttack", later));

        poller.pollDue();

        assertThat(queued()).containsExactly(11L, 13L);
    }

    @Test
    void afterDowntimeEverythingNotYetSeenIsQueuedAndNothingTwice() {
        var later = Instant.now().plus(1, ChronoUnit.MINUTES);
        esiHas(note(11, "OrbitalAttacked", later));
        poller.pollDue();

        // days old by the time of this poll, but not seen before
        esiHas(note(11, "OrbitalAttacked", later), note(20, "OrbitalAttacked", later.plusSeconds(1)),
                note(21, "OrbitalAttacked", later.plusSeconds(2)));
        poller.pollDue();

        assertThat(queued()).containsExactly(11L, 20L, 21L);
    }

    @Test
    void doesNotAskAgainBeforeEsiHasANewerAnswer() {
        var later = Instant.now().plus(1, ChronoUnit.MINUTES);
        esiHas(note(11, "OrbitalAttacked", later));
        poller.pollDue();

        esi.notifications(eveId, EsiResult.updated(List.of(note(30, "OrbitalAttacked", later)),
                Instant.now().plusSeconds(600)));
        poller.pollDue();

        assertThat(queued()).containsExactly(11L);
    }

    @Test
    void aReadThatWasNotKeptIsForgottenSoThatEsiSendsItAllAgain() {
        esiHas(note(11, "OrbitalAttacked", Instant.now()));
        poller.pollDue();
        jdbc.sql("UPDATE watch_character_state SET read_pending = true, next_poll_at = now() - interval '1 second'")
                .update();

        poller.pollDue();

        assertThat(esi.forgottenNotifications()).containsExactly(eveId);
    }

    @Test
    void aFailedReadQueuesNothingAndIsNotAskedAgainAtOnce() {
        esi.notifications(eveId, EsiResult.failed("ESI answered 503"));

        poller.pollDue();

        assertThat(queued()).isEmpty();
        assertThat(jdbc.sql("SELECT next_poll_at > now() + interval '5 minutes' FROM watch_character_state")
                .query(Boolean.class).single()).isTrue();
    }

    @Test
    void aFullListThatStartsAfterTheLastSeenOneIsNotedAsMissed() {
        var later = Instant.now().plus(1, ChronoUnit.MINUTES);
        esiHas(note(11, "OrbitalAttacked", later));
        poller.pollDue();
        var full = new ArrayList<>(LongStream.range(1000, 1500).mapToObj(id -> note(id, "CorpAllBillMsg", later))
                .toList());

        esiHas(full.toArray(CharacterNotification[]::new));
        poller.pollDue();

        assertThat(jdbc.sql("SELECT missed_note FROM watch_rule").query(Boolean.class).single()).isTrue();
    }

    @Test
    void aCharacterWithoutTheScopeOrNeedingReauthorizationIsNotRead() {
        jdbc.sql("UPDATE character SET state = 'NEEDS_REAUTHORIZATION' WHERE public_id = ?").param(character).update();
        esiHas(note(11, "OrbitalAttacked", Instant.now().plusSeconds(60)));

        poller.pollDue();

        assertThat(queued()).isEmpty();
    }

    @Test
    void turningTheSwitchOffDeletesWaitingAlerts() {
        esiHas(note(11, "OrbitalAttacked", Instant.now().plusSeconds(60)));
        poller.pollDue();

        consent.turnOff(owner, character);

        assertThat(queued()).isEmpty();
    }
}
