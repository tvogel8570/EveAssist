package com.eveassist.sde;

import java.util.Optional;

/**
 * An industry activity that a structure or a rig can make cheaper or faster.
 *
 * @param sdeName the name the SDE's industry modifier sources use
 * @param esiName the name ESI's {@code GET /industry/systems} gives its cost index
 */
public enum IndustryActivity {
    MANUFACTURING("manufacturing", "manufacturing"),
    RESEARCH_MATERIAL("researchMaterial", "researching_material_efficiency"),
    RESEARCH_TIME("researchTime", "researching_time_efficiency"),
    COPYING("copying", "copying"),
    INVENTION("invention", "invention"),
    REACTION("reaction", "reaction");

    private final String sdeName;
    private final String esiName;

    IndustryActivity(String sdeName, String esiName) {
        this.sdeName = sdeName;
        this.esiName = esiName;
    }

    public String sdeName() {
        return sdeName;
    }

    public String esiName() {
        return esiName;
    }

    public static Optional<IndustryActivity> ofSdeName(String name) {
        for (var activity : values()) {
            if (activity.sdeName.equals(name)) {
                return Optional.of(activity);
            }
        }
        return Optional.empty();
    }
}
