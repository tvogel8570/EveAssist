package com.eveassist.characters;

import com.eveassist.identity.Viewer;
import java.util.Map;
import java.util.UUID;

/**
 * Where the attack alerts of the viewer's characters stand, for their cards on the Characters page. The {@code characters}
 * module owns this port and the attack watch implements it.
 */
@org.jmolecules.architecture.hexagonal.SecondaryPort
public interface CharacterAlertState {

    enum State {
        OFF,
        /** Switched on, with no rule yet. */
        SETUP,
        ON,
        /** A rule is failing or stopped, or EVE no longer lets the notifications be read. */
        ATTENTION
    }

    /** One entry for each of the viewer's characters. */
    Map<UUID, State> of(Viewer viewer);
}
