package com.eveassist.industry.internal.facility.application;

import com.eveassist.industry.internal.costing.domain.FacilityTerms;
import com.eveassist.industry.internal.facility.domain.StructureType;
import com.eveassist.industry.internal.facility.domain.TaxCategory;
import com.eveassist.sde.IndustryActivity;
import com.eveassist.sde.SecurityBand;
import com.eveassist.sde.TypeId;
import java.math.BigDecimal;
import java.util.EnumMap;
import java.util.List;
import java.util.Map;

/**
 * What a facility is made of when it is added or changed. A name is stripped, and a blank or over-long one is refused,
 * whatever the page allowed. The terms refuse a percent outside 0 to 100 themselves.
 *
 * @param structureType which structure it is, or null
 * @param terms what it does to a manufacturing job, its manufacturing cost index and Manufacturing tax included
 * @param solarSystemId the system it is in, or null when the user does not say. With one, its cost indices are the
 *        system's, shared with the account's other facilities there; without one, they are its own
 * @param securityBand the band for its rigs' scaling when it has no system, otherwise null (the system gives it)
 * @param indices its cost index for each activity besides manufacturing, as typed; an activity with none is a gap
 * @param rigs the rigs fitted, as SDE types, at most three
 * @param taxes its tax in each category besides Manufacturing; a category with none has no tax
 */
public record FacilityValues(
        String name, StructureType structureType, FacilityTerms terms, Integer solarSystemId, SecurityBand securityBand,
        Map<IndustryActivity, BigDecimal> indices, List<TypeId> rigs, Map<TaxCategory, BigDecimal> taxes) {

    public static final int MAX_NAME_LENGTH = 100;
    public static final int MAX_RIGS = 3;
    private static final BigDecimal HUNDRED = BigDecimal.valueOf(100);

    /** A facility with only its manufacturing values, in no system and with no rigs. */
    public FacilityValues(String name, StructureType structureType, FacilityTerms terms) {
        this(name, structureType, terms, null, null, Map.of(), List.of(), Map.of());
    }

    public FacilityValues {
        if (terms == null) {
            throw new IllegalArgumentException("A facility needs its terms");
        }
        name = name == null ? "" : name.strip();
        if (name.isEmpty() || name.length() > MAX_NAME_LENGTH) {
            throw new InvalidFacilityNameException();
        }
        if (solarSystemId != null && securityBand != null) {
            throw new IllegalArgumentException("A facility in a system takes its security band from the system");
        }
        indices = copy(indices, IndustryActivity.class);
        if (indices.containsKey(IndustryActivity.MANUFACTURING)) {
            throw new IllegalArgumentException("The manufacturing cost index is in the terms");
        }
        taxes = copy(taxes, TaxCategory.class);
        if (taxes.containsKey(TaxCategory.MANUFACTURING)) {
            throw new IllegalArgumentException("The Manufacturing tax is in the terms");
        }
        rigs = List.copyOf(rigs);
        if (rigs.size() > MAX_RIGS) {
            throw new IllegalArgumentException("A structure has at most " + MAX_RIGS + " rigs");
        }
        if (!rigs.isEmpty() && solarSystemId == null && securityBand == null) {
            throw new IllegalArgumentException("A facility with rigs needs a solar system or a security band for their scaling");
        }
    }

    private static <K extends Enum<K>> Map<K, BigDecimal> copy(Map<K, BigDecimal> values, Class<K> type) {
        var copied = new EnumMap<K, BigDecimal>(type);
        values.forEach((key, percent) -> {
            if (percent == null || percent.signum() < 0 || percent.compareTo(HUNDRED) > 0) {
                throw new IllegalArgumentException("A percent must be from 0 to 100, was " + percent);
            }
            copied.put(key, percent);
        });
        return java.util.Collections.unmodifiableMap(copied);
    }
}
