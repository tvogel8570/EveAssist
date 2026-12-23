package com.eveassist.characters;

import java.util.Set;
import java.util.UUID;

/**
 * Scopes that one character needs on top of those of the account's turned-on features, because a user chose something
 * for that character alone. The {@code characters} module owns this port and other modules implement it, so that
 * linking asks for them and the Characters page does not call them unused.
 */
@org.jmolecules.architecture.hexagonal.SecondaryPort
public interface CharacterScopeSource {

    Set<String> extraScopes(UUID characterId);
}
