package com.eveassist.sde;

import java.util.List;
import java.util.Set;

/**
 * A rig an Upwell structure can fit for industry, with its bonuses before they are scaled for a system's security.
 *
 * @param fits the structure groups it can be fitted to
 */
public record StructureRig(TypeId type, String name, Set<Integer> fits, int size, SecurityFactors security, List<IndustryBonus> bonuses) {

    public StructureRig {
        fits = Set.copyOf(fits);
        bonuses = List.copyOf(bonuses);
    }
}
