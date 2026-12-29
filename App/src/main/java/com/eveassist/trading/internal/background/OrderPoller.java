package com.eveassist.trading.internal.background;

import com.eveassist.characters.CharactersInBackground;
import com.eveassist.characters.Feature;
import com.eveassist.identity.AccountId;
import com.eveassist.identity.SignIns;
import com.eveassist.logging.LogContext;
import com.eveassist.trading.internal.OrderFetch;
import jakarta.annotation.PreDestroy;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.LinkedHashSet;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.locks.ReentrantLock;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Component;

/**
 * Reads the orders and wallets of the characters that are due: every character of a signed-in account, and with nobody
 * signed in those whose switch is on.
 */
@Component
public class OrderPoller {

    /** Collection while signed out pauses for an account nobody has signed in to for this long. */
    static final Duration IDLE = Duration.ofDays(30);
    /** How long to wait for a character that cannot be read now. */
    static final Duration RETRY = Duration.ofMinutes(10);
    private static final Duration SOONEST = Duration.ofMinutes(1);

    private static final Logger log = LoggerFactory.getLogger(OrderPoller.class);

    private final TradingBackgroundRepository due;
    private final CharactersInBackground characters;
    private final SignIns signIns;
    private final OrderFetch fetch;
    private final Clock clock;
    private final AtomicBoolean running = new AtomicBoolean();
    private final ReentrantLock inRun = new ReentrantLock();
    private volatile boolean stopping;

    OrderPoller(TradingBackgroundRepository due, CharactersInBackground characters, SignIns signIns, OrderFetch fetch,
            Clock clock) {
        this.due = due;
        this.characters = characters;
        this.signIns = signIns;
        this.fetch = fetch;
        this.clock = clock;
    }

    /** Reads every due character once. Does nothing when a run is already going. */
    public void pollDue() {
        if (stopping || !running.compareAndSet(false, true)) {
            return;
        }
        inRun.lock();
        try (var ignored = LogContext.startRun(LogContext.Task.MARKET_ORDER_FETCH)) {
            var signedIn = signIns.signedInNow();
            var switchedOn = due.switchedOn();
            var wanted = new LinkedHashSet<>(switchedOn);
            signedIn.forEach(account -> wanted.addAll(characters.idsOf(account)));
            wanted.removeAll(due.notDue(clock.instant()));
            for (var character : wanted) {
                if (stopping) {
                    return;
                }
                try {
                    poll(character, signedIn, switchedOn);
                } catch (RuntimeException e) {
                    log.error("Market orders: reading character {} failed", character, e);
                }
            }
        } finally {
            inRun.unlock();
            running.set(false);
        }
    }

    private void poll(UUID characterId, Set<AccountId> signedIn, Set<UUID> switchedOn) {
        var now = clock.instant();
        var facts = characters.find(characterId).orElse(null);
        if (facts == null || facts.needsReauthorization() || !facts.scopes().containsAll(OrderFetch.SCOPES)
                || !characters.featuresOn(facts.account()).contains(Feature.MARKET_ORDERS)
                || !signedIn.contains(facts.account()) && (!switchedOn.contains(characterId)
                        || idle(signIns.lastSignedIn(facts.account()).orElse(null), now))) {
            due.next(characterId, now.plus(RETRY));
            return;
        }
        if (!fetch.claim(characterId)) {
            due.next(characterId, now.plus(SOONEST));
            return;
        }
        log.info("Market orders: reading character {} ({}) from ESI", facts.name(), characterId);
        var next = fetch.run(characterId, facts.eveCharacterId());
        var read = clock.instant();
        var soonest = read.plus(SOONEST);
        var dueAt = next.isBefore(soonest) ? soonest : next;
        due.next(characterId, dueAt);
        log.info("Market orders: finished character {} ({}) in {} ms, next read at {}", facts.name(), characterId,
                Duration.between(now, read).toMillis(), dueAt);
    }

    private static boolean idle(Instant lastSignIn, Instant now) {
        return lastSignIn == null || lastSignIn.isBefore(now.minus(IDLE));
    }

    /** Waits a while for a run to finish its character, so that the database pool is still open while it does. */
    @PreDestroy
    void stop() throws InterruptedException {
        stopping = true;
        if (inRun.tryLock(10, TimeUnit.SECONDS)) {
            inRun.unlock();
        }
    }
}
