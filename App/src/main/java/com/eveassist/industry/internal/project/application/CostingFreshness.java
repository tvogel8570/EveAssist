package com.eveassist.industry.internal.project.application;

import com.eveassist.identity.Viewer;
import com.eveassist.industry.internal.facility.application.FacilityOverview;
import com.eveassist.industry.internal.facility.application.FacilityRepository;
import com.eveassist.industry.internal.project.costing.application.CostingStaleness;
import com.eveassist.industry.internal.project.costing.application.StoredCosting;
import com.eveassist.industry.internal.project.domain.Project;
import com.eveassist.industry.internal.project.quote.application.QuoteInputs;
import com.eveassist.sde.SdeService;
import java.util.ArrayList;
import java.util.List;
import org.springframework.stereotype.Component;

/** Why a stored costing is out of date, if it is. The project's page says so, and a quote cannot be issued from such a costing. */
@Component
public class CostingFreshness {

    private final FacilityRepository facilities;
    private final SdeService sde;

    CostingFreshness(FacilityRepository facilities, SdeService sde) {
        this.facilities = facilities;
        this.sde = sde;
    }

    /** The reasons, none when the costing is current. */
    public List<CostingStaleness> reasons(Viewer viewer, Project project, StoredCosting costing) {
        return reasons(viewer, project, costing, facilities.list(viewer));
    }

    /** As above, for a caller that has the viewer's facilities already. */
    public List<CostingStaleness> reasons(
            Viewer viewer, Project project, StoredCosting costing, List<FacilityOverview> viewersFacilities) {
        var reasons = new ArrayList<CostingStaleness>();
        if (costing.costedProjectVersion() != project.version()) {
            reasons.add(CostingStaleness.PROJECT_EDITED);
        }
        if (!costing.sdeVersion().equals(sde.version())) {
            reasons.add(CostingStaleness.SDE_CHANGED);
        }
        var used = QuoteInputs.facilitiesOf(project);
        if (viewersFacilities.stream().anyMatch(facility -> used.contains(facility.id()) && facility.updatedAt().isAfter(costing.costedAt()))) {
            reasons.add(CostingStaleness.FACILITY_CHANGED);
        }
        return reasons;
    }
}
