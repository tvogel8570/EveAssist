package com.eveassist.planetary.internal.application;

import com.eveassist.planetary.internal.domain.Steadiness;
import com.eveassist.planetary.internal.domain.Trend;
import com.eveassist.sde.TypeId;
import java.math.BigDecimal;
import java.util.List;

/**
 * One product of the ranking.
 *
 * @param planetKinds the kinds of planet that have all its raw resources, such as "Barren"; empty when it needs a factory
 * @param read whether its market history has been read; until then there are no figures
 * @param netPerP1 the monthly net ISK per P1 unit, or null when there is no month to go by
 * @param unitsPerDay the units The Forge traded a day, or null when the history has not been read
 * @param trend where the net ISK per P1 has been going over the last days of the stored history
 */
public record RankedProduct(TypeId type, String name, int tier, List<PlanetKind> planetKinds, boolean read,
        Steadiness netPerP1, BigDecimal unitsPerDay, Trend trend) {

    public RankedProduct {
        planetKinds = List.copyOf(planetKinds);
    }

    public boolean needsFactory() {
        return planetKinds.isEmpty();
    }

    public record PlanetKind(TypeId type, String name) {
    }
}
