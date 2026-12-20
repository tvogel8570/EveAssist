package com.eveassist.characters;

import com.eveassist.identity.AccountId;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;

/**
 * A character as a background task sees it, with nobody signed in. Only the background tasks of the attack watch and of
 * market order collection may use it (checked by the architecture tests): page code goes through {@link LinkedCharacters}, which takes a viewer.
 */
public interface CharactersInBackground {

    record Facts(AccountId account, long eveCharacterId, String name, Set<String> scopes,
            boolean needsReauthorization) {
    }

    Optional<Facts> find(UUID characterId);

    /** The ids of an account's characters. */
    List<UUID> idsOf(AccountId account);

    /** The features an account has turned on. */
    Set<Feature> featuresOn(AccountId account);
}
