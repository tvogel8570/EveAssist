package com.eveassist.watch.internal;

import com.eveassist.characters.LinkedCharacter;
import com.eveassist.characters.LinkedCharacters;
import com.eveassist.identity.AccountDataSource;
import com.eveassist.identity.AccountId;
import com.eveassist.identity.Viewer;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import org.springframework.stereotype.Component;

/** The account's watched characters, for the export. No token and no notification. */
@Component
class WatchAccountData implements AccountDataSource {

    private final LinkedCharacters characters;
    private final WatchRepository watch;

    private final RuleRepository rules;

    WatchAccountData(LinkedCharacters characters, WatchRepository watch, RuleRepository rules) {
        this.rules = rules;
        this.characters = characters;
        this.watch = watch;
    }

    @Override
    public Map<String, List<Map<String, Object>>> sections(AccountId account) {
        var own = characters.of(new Viewer(account));
        var stored = watch.stored(own.stream().map(LinkedCharacter::id).toList());
        var byCharacter = rules.ofCharacters(stored.keySet()).stream()
                .collect(java.util.stream.Collectors.groupingBy(RuleRepository.Rule::characterId));
        return Map.of("attackWatch", own.stream().filter(character -> stored.containsKey(character.id())).map(character -> {
            var of = stored.get(character.id());
            var row = new LinkedHashMap<String, Object>();
            row.put("character", character.name());
            row.put("turnedOnAt", of.turnedOnAt().toString());
            if (of.service() != null) {
                row.put("service", of.service().name());
                row.put("tokenSaved", of.secretSaved());
            }
            row.put("rules", byCharacter.getOrDefault(character.id(), List.of()).stream().map(rule -> Map.of(
                    "types", rule.settings().types().stream().map(AlertType::esiName).toList(),
                    "ping", rule.settings().ping().name(),
                    "channel", rule.settings().channel(),
                    "links", rule.settings().links().stream()
                            .map(link -> Map.of("label", link.label(), "url", link.url())).toList(),
                    "stopped", rule.stopped())).toList());
            return (Map<String, Object>) row;
        }).toList());
    }
}
