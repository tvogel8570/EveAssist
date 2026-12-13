package com.eveassist.watch.internal;

import com.eveassist.characters.LinkedCharacters;
import com.eveassist.identity.Viewer;
import java.time.Instant;
import java.util.Optional;
import java.util.UUID;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** The "notification alert" switch of a user's own character. */
@Service
public class WatchConsentService {

    public enum Result { DONE, NOT_FOUND }

    private final LinkedCharacters characters;
    private final WatchRepository watch;

    WatchConsentService(LinkedCharacters characters, WatchRepository watch) {
        this.characters = characters;
        this.watch = watch;
    }

    public boolean on(Viewer viewer, UUID characterId) {
        return own(viewer, characterId) && watch.consentedAt(characterId).isPresent();
    }

    /** When the notifications of the viewer's character were last read, if they ever were. */
    public Optional<Instant> lastRead(Viewer viewer, UUID characterId) {
        return own(viewer, characterId) ? watch.lastReadAt(characterId) : Optional.empty();
    }

    @Transactional
    public Result turnOn(Viewer viewer, UUID characterId) {
        if (!own(viewer, characterId)) {
            return Result.NOT_FOUND;
        }
        watch.consent(characterId);
        return Result.DONE;
    }

    /** Withdraws consent: the character's rules and waiting alerts are deleted. The account's destinations stay. */
    @Transactional
    public Result turnOff(Viewer viewer, UUID characterId) {
        if (!own(viewer, characterId)) {
            return Result.NOT_FOUND;
        }
        watch.withdraw(characterId);
        return Result.DONE;
    }

    private boolean own(Viewer viewer, UUID characterId) {
        return characters.of(viewer).stream().anyMatch(character -> character.id().equals(characterId));
    }
}
