package com.eveassist.industry.internal.facility.application;

import com.eveassist.industry.FacilityId;
import com.eveassist.industry.internal.facility.domain.FacilityService;
import com.eveassist.industry.internal.facility.domain.FacilityStructure;
import com.eveassist.industry.internal.facility.domain.TaxCategory;
import com.eveassist.industry.internal.facility.domain.TypedValues;
import com.eveassist.sde.IndustryActivity;
import com.eveassist.sde.SecurityBand;
import com.eveassist.sde.TypeId;
import java.math.BigDecimal;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * A facility of the viewer's as a page lists it, its values as in {@link FacilityValues} (the indices are the system's when
 * it has one), with when any value last changed and when each index was last typed (the indices are typed, so their age is
 * worth showing).
 */
public record FacilityOverview(
        FacilityId id, String name, FacilityStructure structure, TypedValues typed, boolean structureBonusesTyped,
        Instant updatedAt, Map<IndustryActivity, Instant> indicesEnteredAt, Integer solarSystemId, SecurityBand securityBand,
        Map<IndustryActivity, BigDecimal> indices, List<TypeId> rigs, Map<TaxCategory, BigDecimal> taxes,
        Set<FacilityService> services) {

    public FacilityOverview {
        indicesEnteredAt = Map.copyOf(indicesEnteredAt);
        indices = Map.copyOf(indices);
        rigs = List.copyOf(rigs);
        taxes = Map.copyOf(taxes);
        services = Set.copyOf(services);
    }

    /** When the manufacturing index was last typed, or null when there is none. */
    public Instant indexEnteredAt() {
        return indicesEnteredAt.get(IndustryActivity.MANUFACTURING);
    }

    /** Whether one of its services copies or invents, so that it can be a research facility. */
    public boolean researches() {
        return services.stream().anyMatch(service -> service.runs(IndustryActivity.COPYING) || service.runs(IndustryActivity.INVENTION));
    }

    /** The values as they would be saved again unchanged. */
    public FacilityValues values() {
        return new FacilityValues(name, structure, typed, structureBonusesTyped, solarSystemId, securityBand, indices, rigs,
                taxes, services);
    }
}
