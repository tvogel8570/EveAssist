package com.eveassist.characters;

import com.eveassist.identity.AccountId;
import com.eveassist.identity.Viewer;
import java.util.Collection;
import java.util.List;
import java.util.UUID;

/**
 * What an admin may see of other accounts' characters: the name, the EVE id and whose it is (see
 * requirements/users.md, Admin). Only admin pages use this. No scope, token or ESI data.
 */
public interface CharacterNames {

    /** One character, as an admin sees it. */
    record Named(UUID id, long eveCharacterId, String name, AccountId account) {
    }

    /** The characters with these ids that exist, by name. {@code admin} is the signed-in admin who asks. */
    List<Named> named(Viewer admin, Collection<UUID> characterIds);
}
