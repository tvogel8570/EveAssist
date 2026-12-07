package com.eveassist.industry.internal.facility.domain;

import com.eveassist.industry.internal.costing.domain.FacilityTerms;
import com.eveassist.sde.IndustryActivity;
import com.eveassist.sde.IndustryBonus;
import com.eveassist.sde.SecurityBand;
import com.eveassist.sde.StructureRig;
import com.eveassist.sde.UpwellStructure;
import java.math.BigDecimal;
import java.util.List;
import java.util.function.Predicate;

/**
 * What a facility does to one job of an activity: the {@link FacilityTerms} the costing takes. Pure: the SDE's structure and
 * rigs arrive already read.
 *
 * <ul>
 * <li><b>The structure's bonuses</b> are the SDE's for the structure type, for every activity: an engineering complex's
 * material, time and cost for manufacturing and its time and cost for research, copying and invention, a Tatara's time for
 * reactions. Manufacturing takes the typed ones instead where the bonuses are typed: a structure the SDE does not know, or
 * a facility the migration of 2026-12-03 found typed differently from its structure, so that no cost made before
 * changed.</li>
 * <li><b>The rigs' bonuses.</b> Each rig whose bonus is for the activity and covers the product, scaled by its factor for
 * the security band; a rig that cannot be fitted in the band gives nothing. Several rigs multiply, as the game multiplies
 * a rig's and the structure's (reading C1 and C2). A facility that lists no rigs keeps its typed manufacturing rig
 * values, again so that no cost made before changes.</li>
 * <li><b>The index and the tax</b> are those given; the facility tax and the SCC surcharge are on the same base.</li>
 * </ul>
 */
public final class ActivityTermsRules {

    private static final BigDecimal HUNDRED = BigDecimal.valueOf(100);

    private ActivityTermsRules() {
    }

    /**
     * @param typed what the facility has typed: its structure and rig percents and SCC surcharge
     * @param structureTyped whether manufacturing takes the typed structure bonuses rather than the SDE's
     * @param structure the SDE's structure of the facility's type, or null when it has none
     * @param band the security band for the rigs' scaling, or null when the facility has no rigs
     * @param covers whether a bonus's target filter covers the job's product; a null filter covers everything
     * @param index the activity's cost index
     * @param tax the tax of the job's category
     */
    public static FacilityTerms terms(IndustryActivity activity, TypedValues typed, boolean structureTyped,
            UpwellStructure structure, List<StructureRig> rigs, SecurityBand band, Predicate<Integer> covers, BigDecimal index,
            BigDecimal tax) {
        BigDecimal structureMaterial;
        BigDecimal structureTime;
        BigDecimal structureCost;
        if (activity == IndustryActivity.MANUFACTURING && structureTyped) {
            structureMaterial = typed.structureMaterialPercent();
            structureTime = typed.structureTimePercent();
            structureCost = typed.structureCostPercent();
        } else {
            var bonuses = structure == null ? List.<IndustryBonus>of() : structure.bonuses();
            structureMaterial = combined(bonuses, activity, IndustryBonus.Kind.MATERIAL, covers, BigDecimal.ONE);
            structureTime = combined(bonuses, activity, IndustryBonus.Kind.TIME, covers, BigDecimal.ONE);
            structureCost = combined(bonuses, activity, IndustryBonus.Kind.COST, covers, BigDecimal.ONE);
        }
        BigDecimal rigMaterial;
        BigDecimal rigTime;
        BigDecimal rigCost;
        if (rigs.isEmpty() && activity == IndustryActivity.MANUFACTURING) {
            rigMaterial = typed.rigMaterialPercent();
            rigTime = typed.rigTimePercent();
            rigCost = BigDecimal.ZERO;
        } else {
            rigMaterial = rigs(rigs, band, activity, IndustryBonus.Kind.MATERIAL, covers);
            rigTime = rigs(rigs, band, activity, IndustryBonus.Kind.TIME, covers);
            rigCost = rigs(rigs, band, activity, IndustryBonus.Kind.COST, covers);
        }
        return new FacilityTerms(structureMaterial, rigMaterial, structureTime, rigTime, structureCost, index, tax,
                typed.sccSurchargePercent(), rigCost);
    }

    private static BigDecimal rigs(List<StructureRig> rigs, SecurityBand band, IndustryActivity activity,
            IndustryBonus.Kind kind, Predicate<Integer> covers) {
        var share = BigDecimal.ONE;
        for (var rig : rigs) {
            var factor = band == null ? null : rig.security().in(band);
            if (factor == null) {
                continue;
            }
            share = share.multiply(BigDecimal.ONE.subtract(
                    combined(rig.bonuses(), activity, kind, covers, factor).movePointLeft(2)));
        }
        return percentOff(share);
    }

    /** The bonuses of that kind for the activity that cover the product, each times the factor, multiplied, as a percent. */
    private static BigDecimal combined(List<IndustryBonus> bonuses, IndustryActivity activity, IndustryBonus.Kind kind,
            Predicate<Integer> covers, BigDecimal factor) {
        var share = BigDecimal.ONE;
        for (var bonus : bonuses) {
            if (bonus.activity() == activity && bonus.kind() == kind && covers.test(bonus.targetFilter())) {
                share = share.multiply(BigDecimal.ONE.subtract(bonus.percent().multiply(factor).movePointLeft(2)));
            }
        }
        return percentOff(share);
    }

    private static BigDecimal percentOff(BigDecimal share) {
        var percent = BigDecimal.ONE.subtract(share).multiply(HUNDRED).stripTrailingZeros();
        return percent.scale() < 0 ? percent.setScale(0) : percent;
    }
}
