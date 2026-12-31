package com.eveassist.industry.internal.facility.application;

import com.eveassist.identity.Viewer;
import com.eveassist.industry.FacilityId;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import org.jmolecules.architecture.hexagonal.SecondaryPort;

/** The viewer's facilities. Another account's facility looks missing. */
@SecondaryPort
public interface FacilityRepository {

    /** Says where the facility is. It changes no costing, so it does not mark the facility as changed. False when not the viewer's. */
    boolean setLocation(Viewer viewer, FacilityId id, long locationId);

    /** The viewer's facilities that are said to be at this station or structure. */
    java.util.Set<FacilityId> at(Viewer viewer, long locationId);

    /** The viewer's facilities by name. */
    List<FacilityOverview> list(Viewer viewer);

    Optional<FacilityOverview> find(Viewer viewer, FacilityId id);

    /**
     * The cost indices the viewer has typed for a solar system, which a new facility there starts with. Empty when none
     * are.
     */
    java.util.Map<com.eveassist.sde.IndustryActivity, java.math.BigDecimal> systemIndices(Viewer viewer, int solarSystem);

    /** For each of the viewer's facilities, how many of their Draft projects use it, as the default or for an item. Quoted projects are not counted. */
    Map<FacilityId, Integer> draftProjectsUsing(Viewer viewer);

    FacilityId insert(Viewer viewer, FacilityValues values);

    /**
     * Changes the facility. {@code updatedAt} moves only when a value changed, so saving a form with nothing changed makes no costing out of date,
     * and {@code indexEnteredAt} only when the cost index did. False when there is no such facility.
     */
    boolean update(Viewer viewer, FacilityId id, FacilityValues values);

    /**
     * Deletes the facility, after adding one to the version of every Draft project that uses it (the references are cleared by the database, which
     * would otherwise leave a costing that looks current), and answers how many that was. Empty when there is no such facility.
     */
    Optional<Integer> delete(Viewer viewer, FacilityId id);
}
