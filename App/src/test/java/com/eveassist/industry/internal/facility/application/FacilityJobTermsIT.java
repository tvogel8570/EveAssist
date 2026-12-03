package com.eveassist.industry.internal.facility.application;

import static org.assertj.core.api.Assertions.assertThat;

import com.eveassist.IntegrationTest;
import com.eveassist.identity.Viewer;
import com.eveassist.industry.FacilityId;
import com.eveassist.industry.internal.costing.domain.FacilityTerms;
import com.eveassist.industry.internal.facility.domain.StructureType;
import com.eveassist.industry.internal.facility.domain.TaxCategory;
import com.eveassist.sde.IndustryActivity;
import com.eveassist.sde.TypeId;
import java.math.BigDecimal;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;

/** The terms of a job at a stored facility, with the test SDE's Azbel, copy rig and systems. */
class FacilityJobTermsIT extends IntegrationTest {

    private static final int DODENVALE = 30003814;
    private static final TypeId COMPONENT = new TypeId(1002);
    /** A Tech II jump freighter: a capital, for the tax. */
    private static final TypeId ZETA_FREIGHTER = new TypeId(1020);

    @Autowired
    FacilityEditing editing;

    @Autowired
    FacilityJobTerms jobTerms;

    @Autowired
    FacilityTermsLookup manufacturing;

    /** The developer's Dodenvale Azbel, with its copy rig and the indices of readings C2 and I1. */
    private FacilityId dodenvale(Viewer owner) {
        var typed = new FacilityTerms(BigDecimal.ONE, BigDecimal.ZERO, new BigDecimal("20"), BigDecimal.ZERO, new BigDecimal("4"),
                new BigDecimal("2.16"), BigDecimal.ZERO, new BigDecimal("4"));
        return editing.add(owner, new FacilityValues("Dodenvale - AZBEL", StructureType.AZBEL, typed, DODENVALE, null,
                Map.of(IndustryActivity.COPYING, new BigDecimal("3.72851"), IndustryActivity.INVENTION, new BigDecimal("1.94502")),
                List.of(new TypeId(43729)),
                Map.of(TaxCategory.RESEARCH, BigDecimal.ONE, TaxCategory.MANUFACTURING_CAPITALS, new BigDecimal("2"))));
    }

    private FacilityTerms ready(Viewer owner, FacilityId id, IndustryActivity activity, TypeId product) {
        var terms = jobTerms.termsOf(owner, id, activity, product).orElseThrow();
        assertThat(terms).isInstanceOf(ActivityTerms.Ready.class);
        return ((ActivityTerms.Ready) terms).terms();
    }

    @Test
    void copyingGetsTheStructuresAndTheCopyRigsBonusesItsIndexAndTheResearchTax() {
        var owner = viewerFor(newSub());
        var id = dodenvale(owner);

        var copying = ready(owner, id, IndustryActivity.COPYING, COMPONENT);

        assertThat(copying.structureTimePercent()).isEqualByComparingTo("20");
        assertThat(copying.structureCostPercent()).isEqualByComparingTo("4");
        // Dodenvale is high-sec: the rig at x1
        assertThat(copying.rigTimePercent()).isEqualByComparingTo("20");
        assertThat(copying.rigCostPercent()).isEqualByComparingTo("10");
        assertThat(copying.systemCostIndexPercent()).isEqualByComparingTo("3.72851");
        assertThat(copying.taxPercent()).isEqualByComparingTo("1");
        assertThat(copying.sccSurchargePercent()).isEqualByComparingTo("4");
    }

    @Test
    void inventionGetsNoRigAndNoTaxAndAMissingIndexIsAGap() {
        var owner = viewerFor(newSub());
        var id = dodenvale(owner);

        var invention = ready(owner, id, IndustryActivity.INVENTION, COMPONENT);

        assertThat(invention.rigTimePercent()).isEqualByComparingTo("0");
        assertThat(invention.rigCostPercent()).isEqualByComparingTo("0");
        assertThat(invention.structureTimePercent()).isEqualByComparingTo("20");
        assertThat(invention.systemCostIndexPercent()).isEqualByComparingTo("1.94502");
        assertThat(invention.taxPercent()).isEqualByComparingTo("0");
        assertThat(jobTerms.termsOf(owner, id, IndustryActivity.RESEARCH_MATERIAL, COMPONENT))
                .contains(new ActivityTerms.MissingIndex(IndustryActivity.RESEARCH_MATERIAL));
    }

    @Test
    void manufacturingIsWhatItWasAndACapitalPaysTheCapitalsTax() {
        var owner = viewerFor(newSub());
        var id = dodenvale(owner);

        var component = ready(owner, id, IndustryActivity.MANUFACTURING, COMPONENT);
        var freighter = ready(owner, id, IndustryActivity.MANUFACTURING, ZETA_FREIGHTER);

        // the typed manufacturing values, as the costing has always had them; none of the copy rig's bonuses is for it
        assertThat(component).usingRecursiveComparison().withComparatorForType(BigDecimal::compareTo, BigDecimal.class)
                .isEqualTo(manufacturing.termsOf(owner, id).orElseThrow());
        assertThat(component.taxPercent()).isEqualByComparingTo("0");
        assertThat(freighter.taxPercent()).isEqualByComparingTo("2");
    }

    @Test
    void anotherAccountsFacilityHasNoTerms() {
        var id = dodenvale(viewerFor(newSub()));

        assertThat(jobTerms.termsOf(viewerFor(newSub()), id, IndustryActivity.COPYING, COMPONENT)).isEmpty();
    }
}
