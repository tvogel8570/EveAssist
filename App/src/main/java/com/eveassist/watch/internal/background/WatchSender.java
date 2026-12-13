package com.eveassist.watch.internal.background;

import com.eveassist.characters.CharactersInBackground;
import com.eveassist.logging.LogContext;
import com.eveassist.secrets.SecretCipher;
import com.eveassist.watch.internal.AlertType;
import com.eveassist.watch.internal.DestinationSender;
import com.eveassist.watch.internal.Layout;
import com.eveassist.watch.internal.ServiceType;
import com.eveassist.watch.internal.WatchConsentService;
import jakarta.annotation.PreDestroy;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.locks.ReentrantLock;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

/**
 * Sends the waiting alerts, oldest first for each rule, and stops at a rule's first failure so that the order holds.
 * An alert stays until the service accepts it. A rule that has failed for too long is stopped.
 */
@Component
public class WatchSender {

    private static final Duration FIRST_RETRY = Duration.ofSeconds(30);
    private static final Duration LONGEST_RETRY = Duration.ofMinutes(5);
    /** At most this many for one rule in a run, so that a backlog does not run into the service's rate limit at once. */
    private static final int PER_RULE_AND_RUN = 10;

    private static final Logger log = LoggerFactory.getLogger(WatchSender.class);

    private final WatchBackgroundRepository watch;
    private final CharactersInBackground characters;
    private final SecretCipher cipher;
    private final AlertMessage messages;
    private final List<DestinationSender> senders;
    private final Duration lateAfter;
    private final Duration stopAfter;
    private final Clock clock = Clock.systemUTC();
    private final AtomicBoolean running = new AtomicBoolean();
    private final ReentrantLock inRun = new ReentrantLock();
    private volatile boolean stopping;

    WatchSender(WatchBackgroundRepository watch, CharactersInBackground characters, SecretCipher cipher,
            AlertMessage messages, List<DestinationSender> senders,
            @Value("${eveassist.late-after:PT30M}") Duration lateAfter,
            @Value("${eveassist.watch.stop-after:PT2H}") Duration stopAfter) {
        this.watch = watch;
        this.characters = characters;
        this.cipher = cipher;
        this.messages = messages;
        this.senders = senders;
        this.lateAfter = lateAfter;
        this.stopAfter = stopAfter;
    }

    /** Sends what is due. Does nothing when a run is already going. */
    public void sendDue() {
        if (stopping || !running.compareAndSet(false, true)) {
            return;
        }
        inRun.lock();
        try (var ignored = LogContext.startRun(LogContext.Task.WATCH_SEND)) {
            for (var rule : watch.rulesToSend(clock.instant())) {
                if (stopping) {
                    return;
                }
                try {
                    send(rule);
                } catch (RuntimeException e) {
                    log.error("Attack watch: sending for rule {} failed", rule.key(), e);
                    failed(rule.key(), "EveAssist could not write the message", null);
                }
            }
        } finally {
            inRun.unlock();
            running.set(false);
        }
    }

    private void send(WatchBackgroundRepository.SendRule rule) {
        var facts = characters.find(rule.characterId()).orElse(null);
        if (facts == null) {
            return;
        }
        var service = ServiceType.valueOf(rule.service());
        var sender = senders.stream().filter(s -> s.service() == service).findFirst().orElseThrow();
        var token = cipher.decrypt(WatchConsentService.context(rule.characterId(), "token"), rule.token());
        var missed = rule.missed();
        for (var waiting : watch.waiting(rule.key(), PER_RULE_AND_RUN)) {
            if (stopping || waiting.nextAttemptAt().isAfter(clock.instant())) {
                return;
            }
            var late = Duration.between(waiting.notifiedAt(), clock.instant()).compareTo(lateAfter) > 0;
            var message = messages.write(new AlertMessage.Alert(AlertType.ofEsi(waiting.type()).orElseThrow(),
                    waiting.notifiedAt(), waiting.body(), facts.eveCharacterId(), facts.name(), rule.ping(),
                    null, Layout.FULL, late, missed), sender);
            var result = sender.send(token, rule.channel(), message);
            if (!result.sent()) {
                failed(rule.key(), result.problem(), result.retryAfter());
                return;
            }
            watch.sent(rule.key(), waiting.id(), clock.instant());
            missed = false;
        }
    }

    private void failed(long rule, String problem, Duration retryAfter) {
        var now = clock.instant();
        var first = watch.waiting(rule, 1);
        var attempts = first.isEmpty() ? 0 : first.getFirst().attempts();
        var backOff = FIRST_RETRY.multipliedBy(1L << Math.min(attempts, 10));
        var wait = backOff.compareTo(LONGEST_RETRY) > 0 ? LONGEST_RETRY : backOff;
        if (retryAfter != null && retryAfter.compareTo(wait) > 0) {
            wait = retryAfter;
        }
        if (!first.isEmpty()) {
            watch.retryAt(first.getFirst().id(), now.plus(wait));
        }
        Instant failingSince = watch.failing(rule, now, problem);
        log.warn("Attack watch: an alert of rule {} was not sent: {}", rule, problem);
        if (!failingSince.plus(stopAfter).isAfter(now)) {
            watch.stop(rule);
            log.warn("Attack watch: rule {} is stopped after failing since {}", rule, failingSince);
        }
    }

    @PreDestroy
    void stop() throws InterruptedException {
        stopping = true;
        if (inRun.tryLock(10, TimeUnit.SECONDS)) {
            inRun.unlock();
        }
    }
}
