package com.eveassist.planetary.internal.background;

import com.eveassist.characters.CharactersInBackground;
import com.eveassist.characters.Feature;
import com.eveassist.esi.CharacterColony;
import com.eveassist.esi.ColonyPin;
import com.eveassist.esi.EsiClient;
import com.eveassist.esi.EsiResult;
import com.eveassist.logging.LogContext;
import jakarta.annotation.PreDestroy;
import java.time.Clock;
import java.time.Duration;
import java.util.List;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.locks.ReentrantLock;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.stereotype.Component;

/**
 * Reads the colonies of the characters whose account tracks them, signed in or not, and keeps every extractor program.
 * No log line names a system or a planet: beside a character that would say where someone lives.
 */
@Component
public class ColonyPoller {

    /** How long to wait after a read that did not get everything. */
    static final Duration RETRY = Duration.ofMinutes(10);

    private static final Logger log = LoggerFactory.getLogger(ColonyPoller.class);

    private final ColonyBackgroundRepository colonies;
    private final CharactersInBackground characters;
    private final EsiClient esi;
    private final Duration every;
    private final Clock clock = Clock.systemUTC();
    private final AtomicBoolean running = new AtomicBoolean();
    private final ReentrantLock inRun = new ReentrantLock();
    private volatile boolean stopping;

    ColonyPoller(ColonyBackgroundRepository colonies, CharactersInBackground characters, EsiClient esi,
            @Value("${eveassist.planetary.read-every:PT1H}") Duration every) {
        this.colonies = colonies;
        this.characters = characters;
        this.esi = esi;
        this.every = every;
    }

    /** Reads every due character once. Does nothing when a run is already going. */
    public void pollDue() {
        if (stopping || !running.compareAndSet(false, true)) {
            return;
        }
        inRun.lock();
        try (var ignored = LogContext.startRun(LogContext.Task.COLONY_POLL)) {
            var tracked = characters.withFeature(Feature.PLANETARY);
            // what a read wrote just as its account turned tracking off goes here
            colonies.deleteAllBut(tracked.stream().map(CharactersInBackground.Tracked::characterId).toList());
            for (var character : tracked) {
                if (stopping) {
                    return;
                }
                var facts = character.facts();
                // what is stored stays until the character can be read again
                if (facts.needsReauthorization() || !facts.scopes().contains(EsiClient.PLANETS_SCOPE)) {
                    continue;
                }
                try {
                    poll(character);
                } catch (DataIntegrityViolationException gone) {
                    log.debug("A character was removed, or stopped being tracked, during its colony read");
                } catch (RuntimeException e) {
                    // the answer may be remembered and not stored: forget it, so that the next read is everything
                    esi.forgetCharacterColonies(facts.eveCharacterId());
                    log.warn("Reading the planetary colonies of character {} failed: {}", character.characterId(),
                            e.getClass().getSimpleName());
                }
            }
        } finally {
            inRun.unlock();
            running.set(false);
        }
    }

    private void poll(CharactersInBackground.Tracked character) {
        var id = character.characterId();
        var eveId = character.facts().eveCharacterId();
        var now = clock.instant();
        if (!colonies.begin(id, character.facts().account(), now, now.plus(RETRY))) {
            return;
        }
        EsiResult<List<CharacterColony>> list = esi.characterColonies(eveId);
        if (list.outcome() == EsiResult.Outcome.UNCHANGED && !colonies.listRead(id)) {
            esi.forgetCharacterColonies(eveId);
            list = esi.characterColonies(eveId);
        }
        if (list.outcome() == EsiResult.Outcome.FAILED) {
            giveUp(id, list.problem());
            return;
        }
        if (list.outcome() == EsiResult.Outcome.UPDATED) {
            colonies.saveColonies(id, list.data(), clock.instant());
        }
        String problem = null;
        for (long planet : colonies.planets(id)) {
            EsiResult<List<ColonyPin>> layout = esi.characterColony(eveId, planet);
            if (layout.outcome() == EsiResult.Outcome.FAILED) {
                problem = layout.problem();
            } else {
                colonies.saveLayout(id, planet, layout.data(), clock.instant());
            }
        }
        if (problem != null) {
            giveUp(id, problem);
            return;
        }
        colonies.markRead(id, clock.instant());
        colonies.finish(id, clock.instant().plus(every), null);
    }

    private void giveUp(java.util.UUID characterId, String problem) {
        log.warn(EsiResult.failureLine("planetary colonies of character " + characterId, problem));
        colonies.finish(characterId, clock.instant().plus(RETRY), problem);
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
