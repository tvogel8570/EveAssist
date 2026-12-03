package com.eveassist.industry.internal.facility.application;

import static org.assertj.core.api.Assertions.assertThat;

import com.eveassist.IntegrationTest;
import com.eveassist.identity.Viewer;
import com.eveassist.industry.FacilityId;
import com.eveassist.industry.internal.costing.domain.FacilityTerms;
import com.eveassist.industry.internal.facility.domain.StructureType;
import com.eveassist.industry.internal.facility.domain.TaxCategory;
import com.eveassist.industry.internal.facility.domain.FacilityService;
import com.eveassist.industry.internal.facility.domain.FacilityStructure;
import java.util.Set;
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


    /** The developer's Dodenvale Azbel, with its copy rig and the indices of readings C2 and I1. */
    private FacilityId dodenvale(Viewer owner) {
        var typed = new FacilityTerms(BigDecimal.ONE, BigDecimal.ZERO, new BigDecimal("20"), BigDecimal.ZERO, new BigDecimal("4"),
                new BigDecimal("2.16"), BigDecimal.ZERO, new BigDecimal("4"));
        return editing.add(owner, new FacilityValues("Dodenvale - AZBEL", StructureType.AZBEL.structure(), typed, DODENVALE, null,
                Map.of(IndustryActivity.COPYING, new BigDecimal("3.72851"), IndustryActivity.INVENTION, new BigDecimal("1.94502")),
                List.of(new TypeId(43729)),
                Map.of(TaxCategory.RESEARCH, BigDecimal.ONE, TaxCategory.MANUFACTURING_CAPITALS, new BigDecimal("2")),
                Set.of(FacilityService.MANUFACTURING_PLANT, FacilityService.RESEARCH_LAB, FacilityService.INVENTION_LAB)));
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
                .isEqualTo(new FacilityTerms(BigDecimal.ONE, BigDecimal.ZERO, new BigDecimal("20"), BigDecimal.ZERO,
                        new BigDecimal("4"), new BigDecimal("2.16"), BigDecimal.ZERO, new BigDecimal("4")));
        assertThat(component.taxPercent()).isEqualByComparingTo("0");
        assertThat(freighter.taxPercent()).isEqualByComparingTo("2");
    }

    @Test
    void aJobNoServiceRunsIsNotOfferedAsN2() {
        var owner = viewerFor(newSub());
        var azbel = dodenvale(owner);
        var typed = new FacilityTerms(BigDecimal.ZERO, BigDecimal.ZERO, BigDecimal.ZERO, BigDecimal.ZERO, BigDecimal.ZERO,
                new BigDecimal("2.21344"), new BigDecimal("0.25"), new BigDecimal("4"));
        Map<IndustryActivity, BigDecimal> invention = Map.of(IndustryActivity.INVENTION, new BigDecimal("1.99"));
        // the Federal Navy Academy has a Factory and no Laboratory (N2); Duvolle Laboratories has both (N3)
        var factoryOnly = editing.add(owner, new FacilityValues("Federal Navy Academy", FacilityStructure.NPC_STATION, typed,
                DODENVALE, null, invention, List.of(), Map.of(), Set.of(FacilityService.NPC_FACTORY)));
        var withLaboratory = editing.add(owner, new FacilityValues("Duvolle Laboratories", FacilityStructure.NPC_STATION, typed,
                null, null, invention, List.of(), Map.of(TaxCategory.INVENTION, new BigDecimal("0.25")),
                Set.of(FacilityService.NPC_FACTORY, FacilityService.NPC_LABORATORY)));

        assertThat(jobTerms.termsOf(owner, azbel, IndustryActivity.REACTION, COMPONENT))
                .contains(new ActivityTerms.NotOffered(IndustryActivity.REACTION));
        assertThat(jobTerms.termsOf(owner, factoryOnly, IndustryActivity.INVENTION, COMPONENT))
                .contains(new ActivityTerms.NotOffered(IndustryActivity.INVENTION));
        var invented = ready(owner, withLaboratory, IndustryActivity.INVENTION, COMPONENT);
        // an NPC station gives no bonus, and its 0.25% tax applies to invention too (N3)
        assertThat(invented.structureTimePercent()).isEqualByComparingTo("0");
        assertThat(invented.structureCostPercent()).isEqualByComparingTo("0");
        assertThat(invented.taxPercent()).isEqualByComparingTo("0.25");
        assertThat(ready(owner, factoryOnly, IndustryActivity.MANUFACTURING, COMPONENT).taxPercent()).isEqualByComparingTo("0.25");
    }

    /** An Azbel typed 9, 9 and 9 for its structure, with no rig, a manufacturing index or none. */
    private FacilityId typedAzbel(Viewer owner, boolean structureBonusesTyped, boolean withIndex) {
        var nine = new BigDecimal("9");
        return editing.add(owner, new FacilityValues("Azbel", StructureType.AZBEL.structure(),
                new com.eveassist.industry.internal.facility.domain.TypedValues(nine, BigDecimal.ZERO, nine, BigDecimal.ZERO, nine,
                        new BigDecimal("4")), structureBonusesTyped, null, null,
                withIndex ? Map.of(IndustryActivity.MANUFACTURING, new BigDecimal("2")) : Map.of(), List.of(), Map.of(),
                Set.of(FacilityService.MANUFACTURING_PLANT)));
    }

    @Test
    void aStructureTheSdeKnowsGivesItsOwnManufacturingBonusesUnlessKeptTyped() {
        var owner = viewerFor(newSub());

        var fromSde = ready(owner, typedAzbel(owner, false, true), IndustryActivity.MANUFACTURING, COMPONENT);
        var keptTyped = ready(owner, typedAzbel(owner, true, true), IndustryActivity.MANUFACTURING, COMPONENT);

        // the Azbel's 1%, 20% and 4%, whatever is typed
        assertThat(fromSde.structureMaterialPercent()).isEqualByComparingTo("1");
        assertThat(fromSde.structureTimePercent()).isEqualByComparingTo("20");
        assertThat(fromSde.structureCostPercent()).isEqualByComparingTo("4");
        assertThat(keptTyped.structureTimePercent()).isEqualByComparingTo("9");
        assertThat(keptTyped.structureCostPercent()).isEqualByComparingTo("9");
    }

    @Test
    void aFacilityWithNoManufacturingIndexIsAGapAndNotRefused() {
        var owner = viewerFor(newSub());
        var id = typedAzbel(owner, false, false);

        assertThat(jobTerms.termsOf(owner, id, IndustryActivity.MANUFACTURING, COMPONENT))
                .contains(new ActivityTerms.MissingIndex(IndustryActivity.MANUFACTURING));
    }

    @Test
    void anotherAccountsFacilityHasNoTerms() {
        var id = dodenvale(viewerFor(newSub()));

        assertThat(jobTerms.termsOf(viewerFor(newSub()), id, IndustryActivity.COPYING, COMPONENT)).isEmpty();
    }
}
