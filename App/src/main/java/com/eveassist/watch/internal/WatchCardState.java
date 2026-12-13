package com.eveassist.watch.internal;

import com.eveassist.characters.CharacterAlertState;
import com.eveassist.characters.LinkedCharacter;
import com.eveassist.characters.LinkedCharacters;
import com.eveassist.esi.EsiClient;
import com.eveassist.identity.Viewer;
import java.util.Map;
import java.util.UUID;
import java.util.stream.Collectors;
import org.springframework.stereotype.Component;

/** The state each character's card shows. */
@Component
class WatchCardState implements CharacterAlertState {

    private final LinkedCharacters characters;
    private final WatchRepository watch;
    private final RuleRepository rules;

    WatchCardState(LinkedCharacters characters, WatchRepository watch, RuleRepository rules) {
        this.characters = characters;
        this.watch = watch;
        this.rules = rules;
    }

    @Override
    public Map<UUID, State> of(Viewer viewer) {
        var own = characters.of(viewer);
        var ids = own.stream().map(LinkedCharacter::id).toList();
        var on = watch.turnedOn(ids);
        var byCharacter = rules.ofCharacters(ids).stream()
                .collect(Collectors.groupingBy(RuleRepository.Rule::characterId));
        return own.stream().collect(Collectors.toMap(LinkedCharacter::id, character -> {
            if (!on.containsKey(character.id())) {
                return State.OFF;
            }
            var made = byCharacter.get(character.id());
            if (made == null) {
                return State.SETUP;
            }
            var readable = !character.needsReauthorization()
                    && character.scopes().contains(EsiClient.NOTIFICATIONS_SCOPE);
            return !readable || made.stream().anyMatch(rule -> rule.stopped() || rule.failingSince() != null)
                    ? State.ATTENTION : State.ON;
        }));
    }
}
