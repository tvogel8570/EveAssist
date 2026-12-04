package com.eveassist.industry.internal.facility.domain;

import static org.assertj.core.api.Assertions.assertThat;

import com.eveassist.industry.internal.costing.domain.FacilityTerms;
import com.eveassist.industry.internal.costing.domain.JobCosting;
import com.eveassist.sde.IndustryActivity;
import com.eveassist.sde.IndustryBonus;
import com.eveassist.sde.SecurityBand;
import com.eveassist.sde.SecurityFactors;
import com.eveassist.sde.StructureRig;
import com.eveassist.sde.TypeId;
import com.eveassist.sde.UpwellStructure;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.util.List;
import java.util.Set;
import java.util.function.Predicate;
import org.junit.jupiter.api.Test;

/**
 * The terms of a job, checked against the developer's game readings of 2026-12-02 (requirements, Costing components): C2
 * (copying a Thorax) and I1 (inventing a Phobos) in the Dodenvale Azbel with its copy rig, and R1 (a reaction) in the
 * J100640 Tatara with no rig. The structures and rigs carry the SDE's values.
 */
class ActivityTermsRulesTest {

    private static final BigDecimal ZERO = BigDecimal.ZERO;
    private static final Predicate<Integer> EVERYTHING = filter -> true;

    private static IndustryBonus bonus(IndustryActivity activity, IndustryBonus.Kind kind, Integer filter, String percent) {
        return new IndustryBonus(activity, kind, filter, new BigDecimal(percent));
    }

    private static final UpwellStructure AZBEL = new UpwellStructure(new TypeId(35826), "Azbel", 1404, 3, List.of(
            bonus(IndustryActivity.MANUFACTURING, IndustryBonus.Kind.MATERIAL, null, "1"),
            bonus(IndustryActivity.COPYING, IndustryBonus.Kind.TIME, null, "20"),
            bonus(IndustryActivity.COPYING, IndustryBonus.Kind.COST, null, "4"),
            bonus(IndustryActivity.INVENTION, IndustryBonus.Kind.TIME, null, "20"),
            bonus(IndustryActivity.INVENTION, IndustryBonus.Kind.COST, null, "4")));
    private static final UpwellStructure TATARA = new UpwellStructure(new TypeId(35836), "Tatara", 1406, 3,
            List.of(bonus(IndustryActivity.REACTION, IndustryBonus.Kind.TIME, null, "25")));
    private static final SecurityFactors ENGINEERING = new SecurityFactors(BigDecimal.ONE, new BigDecimal("1.9"), new BigDecimal("2.1"));
    private static final StructureRig COPY_RIG = new StructureRig(new TypeId(43729), "Standup L-Set Blueprint Copy Optimization I",
            Set.of(1404), 3, ENGINEERING, List.of(bonus(IndustryActivity.COPYING, IndustryBonus.Kind.TIME, null, "20"),
                    bonus(IndustryActivity.COPYING, IndustryBonus.Kind.COST, null, "10")));
    private static final StructureRig REACTOR_RIG = new StructureRig(new TypeId(46496), "Standup L-Set Reactor Efficiency I",
            Set.of(1406), 3, new SecurityFactors(null, BigDecimal.ONE, new BigDecimal("1.1")),
            List.of(bonus(IndustryActivity.REACTION, IndustryBonus.Kind.TIME, 16, "20"),
                    bonus(IndustryActivity.REACTION, IndustryBonus.Kind.MATERIAL, 16, "2")));
    private static final StructureRig THUKKER_RIG = new StructureRig(new TypeId(45640), "Thukker", Set.of(1404), 2,
            new SecurityFactors(new BigDecimal("0.1"), new BigDecimal("1.9"), new BigDecimal("0.1")),
            List.of(bonus(IndustryActivity.MANUFACTURING, IndustryBonus.Kind.MATERIAL, 13, "3.7")));

    /** As the facility form types an Azbel's manufacturing values: the structure's, the SCC's 4%, and no rig. */
    private static final TypedValues TYPED = new TypedValues(BigDecimal.ONE, ZERO, new BigDecimal("20"), ZERO,
            new BigDecimal("4"), new BigDecimal("4"));

    private static long whole(BigDecimal amount) {
        return amount.setScale(0, RoundingMode.HALF_UP).longValueExact();
    }

    @Test
    void copyingAThoraxInTheDodenvaleAzbelIsAsC2() {
        var terms = ActivityTermsRules.terms(IndustryActivity.COPYING, TYPED, true, AZBEL, List.of(COPY_RIG), SecurityBand.HIGH,
                EVERYTHING, new BigDecimal("3.72851"), ZERO);

        assertThat(terms.structureTimePercent()).isEqualByComparingTo("20");
        assertThat(terms.rigTimePercent()).isEqualByComparingTo("20");
        assertThat(terms.structureCostPercent()).isEqualByComparingTo("4");
        assertThat(terms.rigCostPercent()).isEqualByComparingTo("10");
        assertThat(terms.structureMaterialPercent()).isEqualByComparingTo("0");
        // the hover of C2, on 2% of 87,760,100
        var cost = JobCosting.installCostLines(new BigDecimal("1755202"), terms);
        assertThat(whole(cost.jobFee())).isEqualTo(65_443);
        assertThat(whole(cost.structureBonus())).isEqualTo(-8_900);
        assertThat(whole(cost.total())).isEqualTo(126_751);
    }

    @Test
    void inventingAPhobosThereIsAsI1AndTheCopyRigGivesNothing() {
        var terms = ActivityTermsRules.terms(IndustryActivity.INVENTION, TYPED, true, AZBEL, List.of(COPY_RIG), SecurityBand.HIGH,
                EVERYTHING, new BigDecimal("1.94502"), ZERO);

        assertThat(terms.rigTimePercent()).isEqualByComparingTo("0");
        assertThat(terms.rigCostPercent()).isEqualByComparingTo("0");
        assertThat(terms.structureTimePercent()).isEqualByComparingTo("20");
        assertThat(whole(JobCosting.installCostLines(new BigDecimal("3656932"), terms).total())).isEqualTo(214_560);
    }

    @Test
    void aReactionInTheTataraIsAsR1() {
        var terms = ActivityTermsRules.terms(IndustryActivity.REACTION, TYPED, true, TATARA, List.of(), SecurityBand.NULL_OR_WORMHOLE,
                EVERYTHING, new BigDecimal("0.13914"), ZERO);

        // the Tatara shortens it and gives no job cost bonus: 169 + 4,858 on a base of 121,461
        assertThat(terms.structureTimePercent()).isEqualByComparingTo("25");
        assertThat(terms.structureCostPercent()).isEqualByComparingTo("0");
        var cost = JobCosting.installCostLines(new BigDecimal("121461"), terms);
        assertThat(whole(cost.jobFee())).isEqualTo(169);
        assertThat(whole(cost.total())).isEqualTo(5_027);
    }

    @Test
    void aReactorRigInAWormholeIsScaledAndCoversOnlyItsReactions() {
        var hybrid = ActivityTermsRules.terms(IndustryActivity.REACTION, TYPED, true, TATARA, List.of(REACTOR_RIG),
                SecurityBand.NULL_OR_WORMHOLE, filter -> filter == null || filter == 16, BigDecimal.ONE, ZERO);
        var other = ActivityTermsRules.terms(IndustryActivity.REACTION, TYPED, true, TATARA, List.of(REACTOR_RIG),
                SecurityBand.NULL_OR_WORMHOLE, filter -> filter == null, BigDecimal.ONE, ZERO);

        assertThat(hybrid.rigTimePercent()).isEqualByComparingTo("22");
        assertThat(hybrid.rigMaterialPercent()).isEqualByComparingTo("2.2");
        assertThat(other.rigTimePercent()).isEqualByComparingTo("0");
    }

    @Test
    void aRigThatCannotBeFittedInTheBandGivesNothingAndTwoRigsMultiply() {
        var highSec = ActivityTermsRules.terms(IndustryActivity.REACTION, TYPED, true, TATARA, List.of(REACTOR_RIG), SecurityBand.HIGH,
                EVERYTHING, BigDecimal.ONE, ZERO);
        var twoRigs = ActivityTermsRules.terms(IndustryActivity.COPYING, TYPED, true, AZBEL, List.of(COPY_RIG, COPY_RIG),
                SecurityBand.HIGH, EVERYTHING, BigDecimal.ONE, ZERO);

        assertThat(highSec.rigTimePercent()).isEqualByComparingTo("0");
        // 1 - 0.8 x 0.8
        assertThat(twoRigs.rigTimePercent()).isEqualByComparingTo("36");
    }

    @Test
    void manufacturingKeepsTheTypedValuesAndTheTypedRigUntilARigIsListed() {
        var typedRig = new TypedValues(BigDecimal.ONE, new BigDecimal("2"), new BigDecimal("20"), new BigDecimal("20"),
                new BigDecimal("4"), new BigDecimal("4"));

        var noRigs = ActivityTermsRules.terms(IndustryActivity.MANUFACTURING, typedRig, true, AZBEL, List.of(), null, EVERYTHING,
                new BigDecimal("2.16"), new BigDecimal("0.25"));
        var thukkerInLowSec = ActivityTermsRules.terms(IndustryActivity.MANUFACTURING, typedRig, true, AZBEL, List.of(THUKKER_RIG),
                SecurityBand.LOW, EVERYTHING, new BigDecimal("2.16"), ZERO);

        assertThat(noRigs.structureMaterialPercent()).isEqualByComparingTo("1");
        assertThat(noRigs.rigMaterialPercent()).isEqualByComparingTo("2");
        assertThat(noRigs.rigTimePercent()).isEqualByComparingTo("20");
        assertThat(noRigs.taxPercent()).isEqualByComparingTo("0.25");
        // the listed rig replaces the typed one: 3.7% x 1.9
        assertThat(thukkerInLowSec.rigMaterialPercent()).isEqualByComparingTo("7.03");
        assertThat(thukkerInLowSec.rigTimePercent()).isEqualByComparingTo("0");
    }

    @Test
    void aStructureTheSdeGivesNothingForGivesNoBonusBesidesManufacturing() {
        var terms = ActivityTermsRules.terms(IndustryActivity.COPYING, TYPED, true, null, List.of(), null, EVERYTHING, BigDecimal.ONE, ZERO);

        assertThat(terms.structureTimePercent()).isEqualByComparingTo("0");
        assertThat(terms.structureCostPercent()).isEqualByComparingTo("0");
    }
}
