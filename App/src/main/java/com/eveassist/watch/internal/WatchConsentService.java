package com.eveassist.watch.internal;

import com.eveassist.characters.LinkedCharacter;
import com.eveassist.characters.LinkedCharacters;
import com.eveassist.identity.Viewer;
import com.eveassist.secrets.SecretCipher;
import java.util.Optional;
import java.util.UUID;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** What a user does for their own character: the "notification alert" switch and the Slack token. */
@Service
public class WatchConsentService {

    private static final int LONGEST_TOKEN = 500;

    public enum Result { DONE, NOT_FOUND, NOT_TURNED_ON, INVALID_TOKEN }

    /** The state of one character's switch. The token is never given out, only whether one is saved. */
    public record Status(boolean on, boolean tokenSaved) {
    }

    private final LinkedCharacters characters;
    private final WatchRepository watch;
    private final SecretCipher cipher;

    private final RuleRepository rules;

    WatchConsentService(LinkedCharacters characters, WatchRepository watch, SecretCipher cipher,
            RuleRepository rules) {
        this.rules = rules;
        this.characters = characters;
        this.watch = watch;
        this.cipher = cipher;
    }

    public Optional<Status> status(Viewer viewer, UUID characterId) {
        return own(viewer, characterId).map(character -> {
            var stored = watch.stored(java.util.List.of(characterId)).get(characterId);
            return new Status(stored != null, stored != null && stored.secretSaved());
        });
    }

    @Transactional
    public Result turnOn(Viewer viewer, UUID characterId) {
        if (own(viewer, characterId).isEmpty()) {
            return Result.NOT_FOUND;
        }
        watch.consent(characterId);
        return Result.DONE;
    }

    /** Withdraws consent: the character's rules, waiting alerts and Slack token are deleted. */
    @Transactional
    public Result turnOff(Viewer viewer, UUID characterId) {
        if (own(viewer, characterId).isEmpty()) {
            return Result.NOT_FOUND;
        }
        watch.withdraw(characterId);
        return Result.DONE;
    }

    @Transactional
    public Result saveSlackToken(Viewer viewer, UUID characterId, String token) {
        if (own(viewer, characterId).isEmpty()) {
            return Result.NOT_FOUND;
        }
        if (watch.consentedAt(characterId).isEmpty()) {
            return Result.NOT_TURNED_ON;
        }
        var value = token == null ? "" : token.strip();
        if (value.isEmpty() || value.length() > LONGEST_TOKEN || value.chars().anyMatch(Character::isWhitespace)) {
            return Result.INVALID_TOKEN;
        }
        watch.saveDestination(characterId, ServiceType.SLACK);
        watch.saveSecret(characterId, "token", cipher.encrypt(context(characterId, "token"), value));
        // a new token may be the cure for a stopped rule
        rules.startAgainForCharacter(characterId);
        return Result.DONE;
    }

    /** What a destination secret belongs to, so that it decrypts for no other character or setting. */
    public static String context(UUID characterId, String setting) {
        return "watch:" + characterId + ":" + setting;
    }

    private Optional<LinkedCharacter> own(Viewer viewer, UUID characterId) {
        return characters.of(viewer).stream().filter(character -> character.id().equals(characterId)).findFirst();
    }
}
