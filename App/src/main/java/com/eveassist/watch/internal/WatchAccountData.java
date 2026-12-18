package com.eveassist.watch.internal;

import com.eveassist.characters.LinkedCharacter;
import com.eveassist.characters.LinkedCharacters;
import com.eveassist.identity.AccountDataSource;
import com.eveassist.identity.AccountId;
import com.eveassist.identity.Viewer;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.stream.Collectors;
import org.springframework.stereotype.Component;

/** The account's watched characters and destinations, for the export. No token and no notification. */
@Component
class WatchAccountData implements AccountDataSource {

    private final LinkedCharacters characters;
    private final WatchRepository watch;
    private final RuleRepository rules;
    private final DestinationRepository destinations;

    WatchAccountData(LinkedCharacters characters, WatchRepository watch, RuleRepository rules,
            DestinationRepository destinations) {
        this.characters = characters;
        this.watch = watch;
        this.rules = rules;
        this.destinations = destinations;
    }

    @Override
    public Map<String, List<Map<String, Object>>> sections(AccountId account) {
        var own = characters.of(new Viewer(account));
        var on = watch.turnedOn(own.stream().map(LinkedCharacter::id).toList());
        var byCharacter = rules.ofCharacters(on.keySet()).stream()
                .collect(Collectors.groupingBy(RuleRepository.Rule::characterId));
        var saved = destinations.of(account);
        var named = saved.stream().collect(Collectors.toMap(DestinationRepository.Destination::id,
                DestinationRepository.Destination::name));
        var watched = own.stream().filter(character -> on.containsKey(character.id())).map(character -> {
            var row = new LinkedHashMap<String, Object>();
            row.put("character", character.name());
            row.put("turnedOnAt", on.get(character.id()).toString());
            row.put("rules", byCharacter.getOrDefault(character.id(), List.of()).stream()
                    .map(rule -> rule(rule, named)).toList());
            return (Map<String, Object>) row;
        }).toList();
        var places = saved.stream().map(destination -> Map.<String, Object>of(
                "name", destination.name(), "service", destination.service().name())).toList();
        return Map.of("attackWatch", watched, "attackDestinations", places);
    }

    private static Map<String, Object> rule(RuleRepository.Rule rule, Map<UUID, String> destinationNames) {
        var settings = rule.settings();
        var row = new LinkedHashMap<String, Object>();
        row.put("types", settings.types().stream().map(AlertType::esiName).toList());
        row.put("destination", destinationNames.get(settings.destination()));
        row.put("channel", settings.channel());
        row.put("ping", settings.ping().name());
        row.put("layout", settings.layout().name());
        if (settings.intro() != null) {
            row.put("introLine", settings.intro());
        }
        row.put("stopped", rule.stopped());
        return row;
    }
}
