package com.eveassist.esi;

import java.time.Instant;

/** One of a character's planetary colonies. {@code lastUpdate} is when ESI's copy of it last changed. */
public record CharacterColony(int solarSystemId, long planetId, String planetType, int upgradeLevel, int numPins,
        Instant lastUpdate) {
}
