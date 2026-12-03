package com.eveassist.industry.internal.facility.application;

import com.eveassist.industry.FacilityId;
import com.eveassist.industry.internal.costing.domain.FacilityTerms;
import com.eveassist.industry.internal.facility.domain.FacilityService;
import com.eveassist.industry.internal.facility.domain.FacilityStructure;
import com.eveassist.industry.internal.facility.domain.StructureType;
import com.eveassist.industry.internal.facility.domain.TaxCategory;
import com.eveassist.sde.IndustryActivity;
import com.eveassist.sde.SecurityBand;
import com.eveassist.sde.TypeId;
import java.math.BigDecimal;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * A facility of the viewer's as a page lists it: what it does to a manufacturing job, which structure it is (none when not
 * said), when any value last changed, and when its manufacturing cost index was last typed (the index is typed, so its age
 * is worth showing). Its other values are as in {@link FacilityValues}: the indices are the system's when it has one.
 */
public record FacilityOverview(
        FacilityId id, String name, FacilityStructure structure, FacilityTerms terms, Instant updatedAt, Instant indexEnteredAt,
        Integer solarSystemId, SecurityBand securityBand, Map<IndustryActivity, BigDecimal> indices, List<TypeId> rigs,
        Map<TaxCategory, BigDecimal> taxes, Set<FacilityService> services) {

    public FacilityOverview {
        indices = Map.copyOf(indices);
        rigs = List.copyOf(rigs);
        taxes = Map.copyOf(taxes);
        services = Set.copyOf(services);
    }

    /** The structure as the current form lists it, null for none or for one it does not list (a citadel). */
    public StructureType structureType() {
        return StructureType.of(structure).orElse(null);
    }

    /** The values as they would be saved again unchanged. */
    public FacilityValues values() {
        return new FacilityValues(name, structure, terms, solarSystemId, securityBand, indices, rigs, taxes, services);
    }
}
