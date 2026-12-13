package com.eveassist.watch.internal;

import com.eveassist.characters.CharacterScopeSource;
import com.eveassist.esi.EsiClient;
import java.util.Set;
import java.util.UUID;
import org.springframework.stereotype.Component;

/** A character whose switch is on needs to grant reading its notifications, and may grant structure names. */
@Component
class WatchScopes implements CharacterScopeSource {

    private final WatchRepository watch;

    WatchScopes(WatchRepository watch) {
        this.watch = watch;
    }

    @Override
    public Set<String> extraScopes(UUID characterId) {
        return watch.consentedAt(characterId).isPresent()
                ? Set.of(EsiClient.NOTIFICATIONS_SCOPE, EsiClient.STRUCTURES_SCOPE)
                : Set.of();
    }
}
