package com.eveassist.industry.internal.project.application;

import com.eveassist.industry.ProjectId;
import com.eveassist.industry.internal.project.domain.ProjectConfig;
import org.jmolecules.architecture.cqrs.annotation.Command;

/**
 * Sets the rates, the quote, the price side, the split policy, the default facility, the builder and the buyer in one go, and the
 * research facility when {@code setsResearchFacility} says so (null for none); a form without it leaves it as it is.
 */
@Command
public record SetProjectConfigCommand(
        ProjectId project, ProjectConfig config, long expectedVersion, boolean setsResearchFacility,
        com.eveassist.industry.FacilityId researchFacility) {

    /** Leaves the research facility as it is. */
    public SetProjectConfigCommand(ProjectId project, ProjectConfig config, long expectedVersion) {
        this(project, config, expectedVersion, false, null);
    }
}
