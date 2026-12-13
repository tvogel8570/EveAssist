package com.eveassist.watch.internal.background;

import com.eveassist.characters.CharactersInBackground;
import com.eveassist.esi.EsiClient;
import com.eveassist.esi.EsiResult;
import com.eveassist.logging.LogContext;
import jakarta.annotation.PreDestroy;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.UUID;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.locks.ReentrantLock;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Component;

/**
 * Reads the notifications of the watched characters that are due, and queues their alerts. It does not ask again before
 * ESI's cache time has passed.
 */
@Component
public class WatchPoller {

    /** How long to wait after a read that gave nothing, or for a character that cannot be read now. */
    static final Duration RETRY = Duration.ofMinutes(10);
    private static final Duration SOONEST = Duration.ofMinutes(1);

    private static final Logger log = LoggerFactory.getLogger(WatchPoller.class);

    private final WatchBackgroundRepository watch;
    private final NotificationQueue queue;
    private final CharactersInBackground characters;
    private final EsiClient esi;
    private final Clock clock = Clock.systemUTC();
    private final AtomicBoolean running = new AtomicBoolean();
    private final ReentrantLock inRun = new ReentrantLock();
    private volatile boolean stopping;

    WatchPoller(WatchBackgroundRepository watch, NotificationQueue queue, CharactersInBackground characters,
            EsiClient esi) {
        this.watch = watch;
        this.queue = queue;
        this.characters = characters;
        this.esi = esi;
    }

    /** Polls every due character once. Does nothing when a run is already going. */
    public void pollDue() {
        if (stopping || !running.compareAndSet(false, true)) {
            return;
        }
        inRun.lock();
        try (var ignored = LogContext.startRun(LogContext.Task.WATCH_POLL)) {
            for (var character : watch.due(clock.instant())) {
                if (stopping) {
                    return;
                }
                try {
                    poll(character);
                } catch (RuntimeException e) {
                    log.error("Attack watch: polling character {} failed", character, e);
                }
            }
        } finally {
            inRun.unlock();
            running.set(false);
        }
    }

    private void poll(UUID characterId) {
        var facts = characters.find(characterId).orElse(null);
        if (facts == null || facts.needsReauthorization() || !facts.scopes().contains(EsiClient.NOTIFICATIONS_SCOPE)) {
            watch.saveState(characterId, clock.instant().plus(RETRY), false);
            return;
        }
        if (watch.readPending(characterId)) {
            // the last read was not kept, so ESI must not answer "unchanged" to this one
            esi.forgetCharacterNotifications(facts.eveCharacterId());
        }
        watch.saveState(characterId, clock.instant().plus(RETRY), true);
        var result = esi.characterNotifications(facts.eveCharacterId());
        if (result.problem() != null) {
            log.warn(EsiResult.failureLine("notifications of character " + characterId, result.problem()));
            watch.saveState(characterId, clock.instant().plus(RETRY), false);
            return;
        }
        if (result.outcome() == EsiResult.Outcome.UPDATED) {
            queue.queue(characterId, result.data());
        }
        watch.saveState(characterId, next(result.expires()), false);
        watch.readAt(characterId, clock.instant());
    }

    private Instant next(Instant expires) {
        var soonest = clock.instant().plus(SOONEST);
        return expires == null || expires.isBefore(soonest) ? soonest : expires;
    }

    /** Waits a while for a run to finish its character, so that the database pool is still open while it does. */
    @PreDestroy
    void stop() throws InterruptedException {
        stopping = true;
        if (inRun.tryLock(10, java.util.concurrent.TimeUnit.SECONDS)) {
            inRun.unlock();
        }
    }
}
