package com.eveassist.industry.internal.facility.domain;

import com.eveassist.sde.TypeId;

/**
 * Which structure a facility is: an Upwell structure the SDE knows by type (any engineering complex, refinery or citadel),
 * an NPC station, or an Upwell structure that is not said, kept from before structures were chosen from the SDE, which
 * gives no bonus. A facility whose structure is not said at all has none.
 */
public sealed interface FacilityStructure {

    /** An Upwell structure of this SDE type, whose bonuses and the modules it fits come from the SDE. */
    record Upwell(TypeId type) implements FacilityStructure {
    }

    /** An NPC station: no bonus, no rigs, and a Factory or a Laboratory or both (readings N1 to N3). */
    record NpcStation() implements FacilityStructure {
    }

    /**
     * An Upwell structure with no bonus, as facilities typed before 2026-12-03 could be: which citadel or refinery it was
     * cannot be known, so it keeps no bonus until the user chooses the structure.
     */
    record OtherUpwell() implements FacilityStructure {
    }

    FacilityStructure NPC_STATION = new NpcStation();
    FacilityStructure OTHER_UPWELL = new OtherUpwell();
}
