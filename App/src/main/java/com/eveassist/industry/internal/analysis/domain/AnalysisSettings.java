package com.eveassist.industry.internal.analysis.domain;

import com.eveassist.industry.FacilityId;
import com.eveassist.industry.internal.costing.domain.PartsMode;
import com.eveassist.industry.internal.project.domain.PriceSide;
import com.eveassist.industry.internal.project.domain.ProjectBuilder;
import com.eveassist.industry.internal.project.domain.ProjectConfig;
import java.math.BigDecimal;
import org.jmolecules.ddd.annotation.ValueObject;

/**
 * How an analysis costs and sells.
 *
 * @param facility where everything is built, or null for none chosen
 * @param researchFacility where invented items' copying and invention are done, or null for none chosen
 * @param materialPrice the price side materials are bought at, set apart from the selling basis
 * @param fees what is typed, applied as it stands whatever the basis
 */
@ValueObject
public record AnalysisSettings(
        FacilityId facility, FacilityId researchFacility, ProjectBuilder builder, BigDecimal haulingPerCubicMeter,
        PriceSide materialPrice, PartsMode parts, SellingBasis selling, Fees fees) {

    /** Far above any real amount, and well within what the database column holds. */
    private static final BigDecimal MOST = new BigDecimal("1000000000000000");

    public AnalysisSettings {
        if (builder == null || materialPrice == null || parts == null || selling == null || fees == null) {
            throw new IllegalArgumentException(
                    "An analysis needs a builder, a material price side, a parts mode, a selling basis and fees");
        }
        if (haulingPerCubicMeter == null || haulingPerCubicMeter.signum() < 0) {
            throw new IllegalArgumentException("The hauling rate is 0 or more");
        }
    }

    /** With no research facility. */
    public AnalysisSettings(FacilityId facility, ProjectBuilder builder, BigDecimal haulingPerCubicMeter, PriceSide materialPrice,
            PartsMode parts, SellingBasis selling, Fees fees) {
        this(facility, null, builder, haulingPerCubicMeter, materialPrice, parts, selling, fees);
    }

    /** Refuses amounts too large to store, for values as they are entered. */
    public void requireEnterable() {
        if (haulingPerCubicMeter.compareTo(MOST) > 0) {
            throw new IllegalArgumentException("The hauling rate is at most " + MOST);
        }
        fees.requireEnterable();
    }

    /**
     * What a new analysis starts from: the facility, research facility, builder, hauling rate and price side of the
     * account's project defaults, the cheapest parts, and selling by sell order with that basis's starting fees.
     *
     * @param researchFacility the default research facility, or null for none
     */
    public static AnalysisSettings from(ProjectConfig defaults, FacilityId researchFacility) {
        return new AnalysisSettings(defaults.defaultFacility(), researchFacility, defaults.builder(), defaults.settings().iskPerCubicMeter(),
                defaults.priceSide(), PartsMode.CHEAPEST, SellingBasis.SELL_ORDER, SellingBasis.SELL_ORDER.startingFees());
    }
}
