package com.eveassist.characters;

import com.eveassist.identity.AccountId;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;

/**
 * A character as a background task sees it, with nobody signed in. Only the attack watch's background tasks may use it
 * (checked by the architecture tests): page code goes through {@link LinkedCharacters}, which takes a viewer.
 */
public interface CharactersInBackground {

    record Facts(AccountId account, long eveCharacterId, String name, Set<String> scopes,
            boolean needsReauthorization) {
    }

    Optional<Facts> find(UUID characterId);
}
