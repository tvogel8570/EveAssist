package com.eveassist.industry.internal.analysis.web;

import com.eveassist.industry.FacilityId;
import com.eveassist.industry.internal.analysis.domain.AnalysisSettings;
import com.eveassist.industry.internal.analysis.domain.Fees;
import com.eveassist.industry.internal.analysis.domain.SellingBasis;
import com.eveassist.industry.internal.costing.domain.PartsMode;
import com.eveassist.industry.internal.project.domain.PriceSide;
import com.eveassist.industry.internal.project.domain.ProjectBuilder;
import java.math.BigDecimal;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.UUID;

/** The settings form as the page sends it: every field each time, and the ticked branches. */
record AnalysisForm(
        Long expectedVersion, List<Integer> branch, String facility, String researchFacility, PriceSide materialPrice, PartsMode parts,
        SellingBasis selling, BigDecimal salesTaxPercent, BigDecimal brokerFeePercent, BigDecimal flatFee,
        BigDecimal haulingPerCubicMeter, Integer industry, Integer advancedIndustry, BigDecimal implantTimePercent) {

    Set<Integer> branches() {
        return branch == null ? Set.of() : new HashSet<>(branch);
    }

    long version() {
        return required(expectedVersion);
    }

    /** The form has no field for the skills of single blueprints, so those of the analysis stay. */
    AnalysisSettings applyTo(AnalysisSettings current) {
        var chosen = facility == null || facility.isBlank() ? null : new FacilityId(UUID.fromString(facility));
        var research = researchFacility == null || researchFacility.isBlank() ? null : new FacilityId(UUID.fromString(researchFacility));
        var builder = new ProjectBuilder(required(industry), required(advancedIndustry), required(implantTimePercent),
                current.builder().skillLevels());
        var entered = new AnalysisSettings(chosen, research, builder, haulingPerCubicMeter, materialPrice, parts, selling,
                new Fees(salesTaxPercent, brokerFeePercent, flatFee));
        entered.requireEnterable();
        return entered;
    }

    private static <T> T required(T value) {
        if (value == null) {
            throw new IllegalArgumentException("A field of the settings is missing");
        }
        return value;
    }
}
