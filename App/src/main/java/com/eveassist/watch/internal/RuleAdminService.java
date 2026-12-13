package com.eveassist.watch.internal;

import com.eveassist.characters.CharacterNames;
import com.eveassist.identity.AccountNames;
import com.eveassist.identity.AuditLog;
import com.eveassist.identity.Viewer;
import java.util.List;
import java.util.UUID;
import java.util.stream.Collectors;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * What an admin does with alert rules. Only admin pages call it (they are under {@code /admin}, which needs the ADMIN
 * role). It gives out names and settings, never a token or a notification. Every change is written to the audit log.
 */
@Service
public class RuleAdminService {

    private static final int LONGEST_CHANNEL = 80;
    private static final int MOST_LINKS = 5;

    public enum Result { DONE, NOT_FOUND, INVALID_TYPES, INVALID_CHANNEL, INVALID_LINK }

    /** A character whose user has the switch on, with its rules. */
    public record Watched(UUID characterId, String characterName, long eveCharacterId, String accountName,
            boolean tokenSaved, List<RuleRepository.Rule> rules) {
    }

    private final WatchRepository watch;
    private final RuleRepository rules;
    private final CharacterNames names;
    private final AccountNames accounts;
    private final AuditLog audit;

    RuleAdminService(WatchRepository watch, RuleRepository rules, CharacterNames names, AccountNames accounts,
            AuditLog audit) {
        this.watch = watch;
        this.rules = rules;
        this.names = names;
        this.accounts = accounts;
        this.audit = audit;
    }

    public List<Watched> watched(Viewer admin) {
        var ids = watch.consented();
        var stored = watch.stored(ids);
        var byCharacter = rules.ofCharacters(ids).stream()
                .collect(Collectors.groupingBy(RuleRepository.Rule::characterId));
        return names.named(admin, ids).stream()
                .map(character -> new Watched(character.id(), character.name(), character.eveCharacterId(),
                        accounts.displayName(character.account()).orElse(""), stored.get(character.id()).secretSaved(),
                        byCharacter.getOrDefault(character.id(), List.of())))
                .toList();
    }

    @Transactional
    public Result create(Viewer admin, UUID characterId, RuleRepository.Settings settings) {
        var problem = problem(settings);
        if (problem != Result.DONE) {
            return problem;
        }
        if (watch.consentedAt(characterId).isEmpty()) {
            return Result.NOT_FOUND;
        }
        rules.create(characterId, settings);
        record(admin, "ALERT_RULE_CREATED", characterId);
        return Result.DONE;
    }

    @Transactional
    public Result update(Viewer admin, UUID ruleId, RuleRepository.Settings settings) {
        var problem = problem(settings);
        if (problem != Result.DONE) {
            return problem;
        }
        return change(admin, ruleId, "ALERT_RULE_CHANGED", () -> rules.update(ruleId, settings));
    }

    @Transactional
    public Result delete(Viewer admin, UUID ruleId) {
        return change(admin, ruleId, "ALERT_RULE_DELETED", () -> rules.delete(ruleId));
    }

    @Transactional
    public Result startAgain(Viewer admin, UUID ruleId) {
        return change(admin, ruleId, "ALERT_RULE_STARTED_AGAIN", () -> rules.startAgain(ruleId));
    }

    private Result change(Viewer admin, UUID ruleId, String action, Runnable change) {
        var rule = rules.find(ruleId);
        if (rule.isEmpty()) {
            return Result.NOT_FOUND;
        }
        change.run();
        record(admin, action, rule.get().characterId());
        return Result.DONE;
    }

    private void record(Viewer admin, String action, UUID characterId) {
        names.named(admin, List.of(characterId))
                .forEach(character -> audit.record(admin, action, character.account()));
    }

    private static Result problem(RuleRepository.Settings settings) {
        if (settings.types() == null || settings.types().isEmpty()) {
            return Result.INVALID_TYPES;
        }
        var channel = settings.channel();
        if (channel == null || channel.isBlank() || channel.length() > LONGEST_CHANNEL
                || channel.chars().anyMatch(Character::isWhitespace)) {
            return Result.INVALID_CHANNEL;
        }
        if (settings.links().size() > MOST_LINKS || !settings.links().stream().allMatch(LinkTemplate::valid)) {
            return Result.INVALID_LINK;
        }
        return Result.DONE;
    }
}
