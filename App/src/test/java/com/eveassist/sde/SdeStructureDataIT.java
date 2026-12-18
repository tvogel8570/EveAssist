package com.eveassist.sde;

import static org.assertj.core.api.Assertions.assertThat;

import com.eveassist.IntegrationTest;
import java.math.BigDecimal;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;

/** What a facility reads from the test SDE: structures and rigs with their bonuses, target filters, and solar systems. */
class SdeStructureDataIT extends IntegrationTest {

    private static final TypeId AZBEL = new TypeId(35826);
    private static final TypeId TATARA = new TypeId(35836);
    private static final TypeId ATHANOR = new TypeId(35835);
    private static final TypeId COPY_RIG = new TypeId(43729);
    private static final TypeId REACTOR_RIG = new TypeId(46496);
    private static final TypeId THUKKER_RIG = new TypeId(45640);
    private static final TypeId HAULER = new TypeId(1001);
    private static final TypeId COMPONENT = new TypeId(1002);

    @Autowired
    SdeService sde;

    private static IndustryBonus bonus(IndustryActivity activity, IndustryBonus.Kind kind, Integer filter, String percent) {
        return new IndustryBonus(activity, kind, filter, new BigDecimal(percent));
    }

    @Test
    void aStructuresBonusesAreItsOwnMultipliersAsPercents() {
        assertThat(sde.industryStructure(AZBEL).orElseThrow().bonuses()).containsExactlyInAnyOrder(
                bonus(IndustryActivity.COPYING, IndustryBonus.Kind.COST, null, "4"),
                bonus(IndustryActivity.COPYING, IndustryBonus.Kind.TIME, null, "20"),
                bonus(IndustryActivity.INVENTION, IndustryBonus.Kind.COST, null, "4"),
                bonus(IndustryActivity.INVENTION, IndustryBonus.Kind.TIME, null, "20"),
                bonus(IndustryActivity.MANUFACTURING, IndustryBonus.Kind.MATERIAL, null, "1"),
                bonus(IndustryActivity.MANUFACTURING, IndustryBonus.Kind.TIME, null, "20"),
                bonus(IndustryActivity.MANUFACTURING, IndustryBonus.Kind.COST, null, "4"),
                bonus(IndustryActivity.RESEARCH_MATERIAL, IndustryBonus.Kind.TIME, null, "20"));
        assertThat(sde.industryStructure(TATARA).orElseThrow().bonuses())
                .containsExactly(bonus(IndustryActivity.REACTION, IndustryBonus.Kind.TIME, null, "25"));
        // an Athanor and an Astrahus run jobs and give no bonus
        assertThat(sde.industryStructure(ATHANOR).orElseThrow().bonuses()).isEmpty();
        assertThat(sde.industryStructures()).extracting(UpwellStructure::name)
                .containsExactly("Astrahus", "Athanor", "Azbel", "Raitaru", "Sotiyo", "Tatara");
    }

    @Test
    void aRigsBonusIsReadThroughItsEffectWithItsSecurityFactorsAndTheStructuresItFits() {
        var copy = sde.rig(COPY_RIG).orElseThrow();

        assertThat(copy.bonuses()).containsExactlyInAnyOrder(
                bonus(IndustryActivity.COPYING, IndustryBonus.Kind.COST, null, "10"),
                bonus(IndustryActivity.COPYING, IndustryBonus.Kind.TIME, null, "20"));
        assertThat(copy.security()).isEqualTo(new SecurityFactors(BigDecimal.ONE, new BigDecimal("1.9"), new BigDecimal("2.1")));
        assertThat(copy.fits()).containsExactlyInAnyOrder(1657, 1404, 1406);
    }

    @Test
    void aReactorRigHasABonusForEachFilterAndCannotBeFittedInHighSec() {
        var reactor = sde.rig(REACTOR_RIG).orElseThrow();

        assertThat(reactor.bonuses()).containsExactlyInAnyOrder(
                bonus(IndustryActivity.REACTION, IndustryBonus.Kind.TIME, 16, "20"),
                bonus(IndustryActivity.REACTION, IndustryBonus.Kind.MATERIAL, 16, "2"),
                bonus(IndustryActivity.REACTION, IndustryBonus.Kind.TIME, 17, "20"));
        assertThat(reactor.security().in(SecurityBand.HIGH)).isNull();
        assertThat(reactor.security().in(SecurityBand.NULL_OR_WORMHOLE)).isEqualByComparingTo("1.1");
    }

    @Test
    void aThukkerRigsMaterialBonusComesFromTheAttributeItsEffectNames() {
        // 2594 is 0 on it: its bonus is in 2653, which only the effect leads to
        assertThat(sde.rig(THUKKER_RIG).orElseThrow().bonuses())
                .containsExactly(bonus(IndustryActivity.MANUFACTURING, IndustryBonus.Kind.MATERIAL, 13, "3.7"));
    }

    private java.util.List<TypeId> rigsFor(int structure) {
        return sde.rigsFor(sde.industryStructure(new TypeId(structure)).orElseThrow()).stream().map(StructureRig::type).toList();
    }

    /** The developer saw L-Set and M-Set rigs offered for one Azbel (2026-12-03): a rig fits its group and its size only. */
    @Test
    void aStructureFitsOnlyRigsOfItsOwnSize() {
        // the copy rig and the Thukker rig both name the engineering complexes: one is large, the other medium
        assertThat(rigsFor(35826)).containsExactly(COPY_RIG);
        assertThat(rigsFor(35825)).containsExactly(THUKKER_RIG);
        assertThat(rigsFor(35827)).isEmpty();
        assertThat(sde.industryStructure(new TypeId(35826)).orElseThrow().rigSize()).isEqualTo(3);
        assertThat(sde.rig(THUKKER_RIG).orElseThrow().size()).isEqualTo(2);
    }

    @Test
    void theRigsAStructureCanFitLeaveOutOutpostConversionAndUnpublishedRigs() {
        assertThat(rigsFor(35836)).containsExactly(COPY_RIG, REACTOR_RIG);
        // the outpost rig fits citadels, but has no security factors
        assertThat(rigsFor(35832)).isEmpty();
        assertThat(sde.rig(new TypeId(43730))).isEmpty();
    }

    @Test
    void aTargetFilterCoversItsGroupsAndCategoriesAndNoFilterCoversEverything() {
        // filter 3 is the ship category, filter 13 here the component's group
        assertThat(sde.covers(3, HAULER)).isTrue();
        assertThat(sde.covers(3, COMPONENT)).isFalse();
        assertThat(sde.covers(13, COMPONENT)).isTrue();
        assertThat(sde.covers(null, COMPONENT)).isTrue();
        assertThat(sde.covers(999, HAULER)).isFalse();
        assertThat(sde.targetFilter(16)).hasValueSatisfying(filter -> assertThat(filter.name()).isEqualTo("Hybrid Reactions"));
    }

    @Test
    void aServiceModuleFitsTheGroupsAndTypesTheSdeNamesAndKnowsWhereItMayBeOnlined() {
        var plant = sde.serviceModule(new TypeId(35878)).orElseThrow();
        var shipyard = sde.serviceModule(new TypeId(35881)).orElseThrow();

        assertThat(plant.fits(new TypeId(35832), 1657)).isTrue();
        assertThat(plant.allowedIn(SecurityBand.HIGH)).isTrue();
        assertThat(shipyard.fits(AZBEL, 1404)).isTrue();
        assertThat(shipyard.fits(new TypeId(35825), 1404)).isFalse();
        assertThat(shipyard.allowedIn(SecurityBand.HIGH)).isFalse();
        assertThat(shipyard.allowedIn(SecurityBand.LOW)).isTrue();
    }

    @Test
    void aSolarSystemHasItsSecurityBandAndCanBeFoundByName() {
        assertThat(sde.solarSystem(30003814)).hasValueSatisfying(system -> {
            assertThat(system.name()).isEqualTo("Dodenvale");
            assertThat(system.band()).isEqualTo(SecurityBand.HIGH);
        });
        assertThat(sde.solarSystem(31002357).orElseThrow().band()).isEqualTo(SecurityBand.NULL_OR_WORMHOLE);
        assertThat(sde.solarSystem(30002053).orElseThrow().band()).isEqualTo(SecurityBand.LOW);
        assertThat(sde.searchSolarSystems("a", 10)).extracting(SolarSystem::name)
                .containsExactly("Amarr", "Dodenvale", "Jita", "Tama");
        assertThat(sde.searchSolarSystems("j", 10)).extracting(SolarSystem::name).containsExactly("J100640", "Jita");
        assertThat(sde.searchSolarSystems(" ", 10)).isEmpty();
    }

    @Test
    void namesPlanetsAndMoonsForAttackAlerts() {
        assertThat(sde.celestialName(40000001L)).contains("Fixture I");
        assertThat(sde.celestialName(40000002L)).contains("Fixture I - Moon 1");
        assertThat(sde.celestialName(1L)).isEmpty();
    }
}
