package com.eveassist.industry.internal.project.domain;

import com.eveassist.industry.FacilityId;
import org.jmolecules.ddd.annotation.ValueObject;

/**
 * How a project invents. Kept beside its {@link ProjectConfig}, as the account's default research facility is kept beside
 * the defaults' configuration, until both move into it together.
 *
 * @param researchFacility the facility copying and invention jobs are done in, or null for none
 * @param byDefault whether an item with no choice of its own is built from invented copies when its blueprint is invented.
 *        False for projects started before projects could cost invention, so that none changes cost on its own (P4)
 */
@ValueObject
public record ProjectInvention(FacilityId researchFacility, boolean byDefault) {

    /** No research facility, and items typed unless chosen otherwise: every project before invention. */
    public static final ProjectInvention NONE = new ProjectInvention(null, false);

    public ProjectInvention withResearchFacility(FacilityId facility) {
        return new ProjectInvention(facility, byDefault);
    }
}
