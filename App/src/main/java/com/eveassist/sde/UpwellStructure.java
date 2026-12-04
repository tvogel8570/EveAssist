package com.eveassist.sde;

import java.util.List;

/**
 * An Upwell structure that runs industry jobs (an engineering complex, a refinery or a citadel), with the bonuses the
 * structure itself gives, from the SDE's industry modifier sources. A structure that has none, such as an Athanor or an
 * Astrahus, has an empty list.
 *
 * @param group its group: Engineering Complex 1404, Refinery 1406 or Citadel 1657. Rigs say which groups they fit
 */
public record UpwellStructure(TypeId type, String name, int group, int rigSize, List<IndustryBonus> bonuses) {

    public UpwellStructure {
        bonuses = List.copyOf(bonuses);
    }
}
