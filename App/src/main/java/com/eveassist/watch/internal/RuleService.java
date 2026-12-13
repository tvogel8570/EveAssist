package com.eveassist.watch.internal;

import com.eveassist.characters.LinkedCharacter;
import com.eveassist.characters.LinkedCharacters;
import com.eveassist.identity.Viewer;
import java.util.List;
import java.util.UUID;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** A user's alert rules, only ever for their own characters and destinations. */
@Service
public class RuleService {

    private static final int LONGEST_CHANNEL = 80;
    private static final int LONGEST_INTRO = 200;

    public enum Result { DONE, NOT_FOUND, NOT_TURNED_ON, NO_TYPES, INVALID_CHANNEL, INVALID_INTRO, NO_DESTINATION }

    private final LinkedCharacters characters;
    private final WatchRepository watch;
    private final RuleRepository rules;
    private final DestinationRepository destinations;

    RuleService(LinkedCharacters characters, WatchRepository watch, RuleRepository rules,
            DestinationRepository destinations) {
        this.characters = characters;
        this.watch = watch;
        this.rules = rules;
        this.destinations = destinations;
    }

    public List<RuleRepository.Rule> rules(Viewer viewer, UUID characterId) {
        return own(viewer, characterId) ? rules.ofCharacters(List.of(characterId)) : List.of();
    }

    @Transactional
    public Result create(Viewer viewer, UUID characterId, RuleRepository.Settings settings) {
        if (!own(viewer, characterId)) {
            return Result.NOT_FOUND;
        }
        if (watch.consentedAt(characterId).isEmpty()) {
            return Result.NOT_TURNED_ON;
        }
        var cleaned = cleaned(settings);
        var problem = problem(viewer, cleaned);
        if (problem == Result.DONE) {
            rules.create(characterId, cleaned);
        }
        return problem;
    }

    /** A change may be the cure for a stopped rule, such as a corrected channel, so the rule starts again. */
    @Transactional
    public Result update(Viewer viewer, UUID ruleId, RuleRepository.Settings settings) {
        if (ownRule(viewer, ruleId) == null) {
            return Result.NOT_FOUND;
        }
        var cleaned = cleaned(settings);
        var problem = problem(viewer, cleaned);
        if (problem == Result.DONE) {
            rules.update(ruleId, cleaned);
            rules.startAgain(ruleId);
        }
        return problem;
    }

    @Transactional
    public Result delete(Viewer viewer, UUID ruleId) {
        if (ownRule(viewer, ruleId) == null) {
            return Result.NOT_FOUND;
        }
        rules.delete(ruleId);
        return Result.DONE;
    }

    @Transactional
    public Result startAgain(Viewer viewer, UUID ruleId) {
        if (ownRule(viewer, ruleId) == null) {
            return Result.NOT_FOUND;
        }
        rules.startAgain(ruleId);
        return Result.DONE;
    }

    private static RuleRepository.Settings cleaned(RuleRepository.Settings settings) {
        var channel = settings.channel() == null ? "" : settings.channel().strip();
        var intro = settings.intro() == null || settings.intro().isBlank() ? null : settings.intro().strip();
        return new RuleRepository.Settings(settings.types(), settings.ping(), settings.destination(), channel, intro,
                settings.layout());
    }

    private Result problem(Viewer viewer, RuleRepository.Settings settings) {
        if (settings.types() == null || settings.types().isEmpty()) {
            return Result.NO_TYPES;
        }
        if (!validChannel(settings.channel())) {
            return Result.INVALID_CHANNEL;
        }
        var intro = settings.intro();
        if (intro != null && (intro.length() > LONGEST_INTRO || intro.lines().count() > 1)) {
            return Result.INVALID_INTRO;
        }
        if (settings.destination() == null
                || destinations.find(viewer.accountId(), settings.destination()).isEmpty()) {
            return Result.NO_DESTINATION;
        }
        return Result.DONE;
    }

    static boolean validChannel(String channel) {
        return !channel.isEmpty() && channel.length() <= LONGEST_CHANNEL
                && channel.chars().noneMatch(Character::isWhitespace);
    }

    private RuleRepository.Rule ownRule(Viewer viewer, UUID ruleId) {
        return rules.find(ruleId).filter(rule -> own(viewer, rule.characterId())).orElse(null);
    }

    private boolean own(Viewer viewer, UUID characterId) {
        return characters.of(viewer).stream().map(LinkedCharacter::id).anyMatch(characterId::equals);
    }
}
