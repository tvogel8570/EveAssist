package com.eveassist.industry.internal.facility.application;

import com.eveassist.identity.Viewer;
import com.eveassist.industry.FacilityId;
import java.util.List;
import org.jmolecules.architecture.hexagonal.PrimaryPort;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** The facilities page's reads. */
@Service
@PrimaryPort
@Transactional(readOnly = true)
public class FacilityQueries {

    private final FacilityRepository facilities;

    FacilityQueries(FacilityRepository facilities) {
        this.facilities = facilities;
    }

    /** The viewer's facilities by name, each with the number of Draft projects that use it. */
    public List<FacilityListing> list(Viewer viewer) {
        var usage = facilities.draftProjectsUsing(viewer);
        return facilities.list(viewer).stream()
                .map(facility -> new FacilityListing(facility, usage.getOrDefault(facility.id(), 0))).toList();
    }

    /** Those of the viewer's facilities with these ids; one that is not the viewer's, or is gone, is not in it. */
    public java.util.Map<FacilityId, FacilityOverview> overviews(Viewer viewer, java.util.Set<FacilityId> ids) {
        var found = new java.util.HashMap<FacilityId, FacilityOverview>();
        for (var id : ids) {
            facilities.find(viewer, id).ifPresent(facility -> found.put(id, facility));
        }
        return found;
    }

    /** The cost indices the viewer has typed for a solar system, which a new facility there starts with. */
    public java.util.Map<com.eveassist.sde.IndustryActivity, java.math.BigDecimal> systemIndices(Viewer viewer, int solarSystem) {
        return facilities.systemIndices(viewer, solarSystem);
    }

    /** The viewer's facilities that are said to be at this station or structure. */
    public java.util.Set<FacilityId> at(Viewer viewer, long locationId) {
        return facilities.at(viewer, locationId);
    }

    public FacilityOverview find(Viewer viewer, FacilityId id) {
        return facilities.find(viewer, id).orElseThrow(FacilityNotFoundException::new);
    }
}
