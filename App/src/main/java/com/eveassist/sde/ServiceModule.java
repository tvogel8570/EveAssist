package com.eveassist.sde;

import java.util.Set;

/**
 * A structure service module that runs industry jobs (a Manufacturing Plant, a lab, a shipyard, a reactor), with where the
 * SDE lets it be fitted. Which activities it enables is not in the SDE.
 *
 * @param fitsGroups the structure groups it fits ({@code canFitShipGroup})
 * @param fitsTypes the structure types it fits besides ({@code canFitShipType}), as the Capital Shipyard lists them
 * @param notInHighSec it cannot be onlined in high-sec ({@code disallowInHighSec})
 * @param notInEmpire it cannot be onlined in high-sec or low-sec ({@code disallowInEmpireSpace})
 */
public record ServiceModule(TypeId type, String name, Set<Integer> fitsGroups, Set<Integer> fitsTypes, boolean notInHighSec,
                            boolean notInEmpire) {

    public ServiceModule {
        fitsGroups = Set.copyOf(fitsGroups);
        fitsTypes = Set.copyOf(fitsTypes);
    }

    /** Whether it can be fitted to a structure of that type and group. */
    public boolean fits(TypeId structure, int group) {
        return fitsGroups.contains(group) || fitsTypes.contains(structure.value());
    }

    /** Whether it can be onlined in that band. */
    public boolean allowedIn(SecurityBand band) {
        return switch (band) {
            case HIGH -> !notInHighSec && !notInEmpire;
            case LOW -> !notInEmpire;
            case NULL_OR_WORMHOLE -> true;
        };
    }
}
