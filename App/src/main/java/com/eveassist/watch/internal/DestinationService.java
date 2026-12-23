package com.eveassist.watch.internal;

import com.eveassist.identity.Viewer;
import com.eveassist.secrets.SecretCipher;
import java.util.List;
import java.util.UUID;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** A user's destinations. A token is taken in and never given out again. */
@Service
public class DestinationService {

    private static final int LONGEST_NAME = 60;
    private static final int LONGEST_TOKEN = 500;

    public enum Result { DONE, NOT_FOUND, INVALID_NAME, NAME_TAKEN, INVALID_TOKEN, IN_USE }

    /** The result, and the new destination's id when one was made. */
    public record Created(Result result, UUID id) {
    }

    private final DestinationRepository destinations;
    private final RuleRepository rules;
    private final SecretCipher cipher;

    DestinationService(DestinationRepository destinations, RuleRepository rules, SecretCipher cipher) {
        this.destinations = destinations;
        this.rules = rules;
        this.cipher = cipher;
    }

    public List<DestinationRepository.Destination> list(Viewer viewer) {
        return destinations.of(viewer.accountId());
    }

    @Transactional
    public Created createSlack(Viewer viewer, String name, String token) {
        var called = name == null ? "" : name.strip();
        if (called.isEmpty() || called.length() > LONGEST_NAME) {
            return new Created(Result.INVALID_NAME, null);
        }
        if (list(viewer).stream().anyMatch(d -> d.name().equals(called))) {
            return new Created(Result.NAME_TAKEN, null);
        }
        var secret = clean(token);
        if (secret == null) {
            return new Created(Result.INVALID_TOKEN, null);
        }
        var id = UUID.randomUUID();
        destinations.create(viewer.accountId(), id, ServiceType.SLACK, called);
        save(viewer, id, secret);
        return new Created(Result.DONE, id);
    }

    /** A new token may be the cure for stopped rules, so those that use the destination start again. */
    @Transactional
    public Result replaceToken(Viewer viewer, UUID id, String token) {
        if (destinations.find(viewer.accountId(), id).isEmpty()) {
            return Result.NOT_FOUND;
        }
        var secret = clean(token);
        if (secret == null) {
            return Result.INVALID_TOKEN;
        }
        save(viewer, id, secret);
        rules.startAgainForDestination(id);
        return Result.DONE;
    }

    @Transactional
    public Result delete(Viewer viewer, UUID id) {
        var found = destinations.find(viewer.accountId(), id);
        if (found.isEmpty()) {
            return Result.NOT_FOUND;
        }
        if (found.get().rules() > 0) {
            return Result.IN_USE;
        }
        destinations.delete(viewer.accountId(), id);
        return Result.DONE;
    }

    /** What a destination secret belongs to, so that it decrypts for no other destination or setting. */
    public static String context(UUID destinationId, String setting) {
        return "watch-destination:" + destinationId + ":" + setting;
    }

    private void save(Viewer viewer, UUID id, String token) {
        destinations.saveSecret(viewer.accountId(), id, "token", cipher.encrypt(context(id, "token"), token));
    }

    private static String clean(String token) {
        var value = token == null ? "" : token.strip();
        return value.isEmpty() || value.length() > LONGEST_TOKEN || value.chars().anyMatch(Character::isWhitespace)
                ? null : value;
    }
}
