package com.eveassist.sde;

import java.util.List;
import static org.assertj.core.api.Assertions.assertThat;

import com.eveassist.IntegrationTest;
import java.math.BigDecimal;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;

/** The two reads a project's costing needs from the SDE: the volume to haul, and the skills that shorten a blueprint's time. */
class SdeIndustryDataIT extends IntegrationTest {

    private static final TypeId INDUSTRY = new TypeId(3380);
    private static final TypeId NANITE = new TypeId(11442);
    private static final TypeId MECHANICAL = new TypeId(11452);

    private static final TypeId ZETA_FREIGHTER = new TypeId(1020);
    private static final TypeId ZETA_SILO = new TypeId(1021);
    private static final TypeId ZETA_DRONE = new TypeId(1022);
    private static final TypeId POLARIZED = new TypeId(34272);

    @Autowired
    SdeService sde;

    @Test
    void aShipIsHauledPackagedAndAnItemWithoutAPackagedVolumeUsesItsOwn() {
        assertThat(sde.unitVolume(HAULER)).hasValueSatisfying(volume -> assertThat(volume).isEqualByComparingTo("1000"));
        assertThat(sde.unitVolume(COMPONENT)).hasValueSatisfying(volume -> assertThat(volume).isEqualByComparingTo("2"));
        assertThat(sde.unitVolume(TRITANIUM)).hasValueSatisfying(volume -> assertThat(volume).isEqualByComparingTo("0.01"));
    }

    @Test
    void marketProductsAreWhatABlueprintMakesAndTheMarketSells() {
        // Tritanium is sold but nothing makes it, and the Second Ship is made but has no market group
        assertThat(sde.marketProducts()).containsExactlyInAnyOrder(HAULER, COMPONENT, ZETA_FREIGHTER, ZETA_SILO, ZETA_DRONE,
                POLARIZED);
    }

    @Test
    void marketProductsAndMaterialsAddsWhatThoseProductsAreBuiltFrom() {
        var materials = sde.marketProducts().stream()
                .flatMap(product -> sde.recipeFor(product).orElseThrow().materials().stream())
                .map(RecipeMaterial::material).collect(java.util.stream.Collectors.toSet());

        // a material that is neither sold as a product nor made by anything is among them
        assertThat(materials).contains(TRITANIUM);
        assertThat(sde.marketProductsAndMaterials()).containsAll(materials).containsAll(sde.marketProducts())
                .hasSize((int) java.util.stream.Stream.concat(materials.stream(), sde.marketProducts().stream()).distinct().count());
        // used only by a product the market does not sell
        assertThat(sde.materialTypes()).anySatisfy(material ->
                assertThat(sde.marketProductsAndMaterials()).doesNotContain(material));
    }

    @Test
    void aProductCarriesItsTechLevelAndClassAndARecipeThatNeedsItsOwnProductIsLeftOut() {
        // the silo is listed in the same branch
        assertThat(sde.marketProductsUnder(List.of(4)))
                .containsExactly(new MarketProduct(ZETA_FREIGHTER, 4, TechLevel.TWO, ProductClass.CAPITAL_SHIP),
                        new MarketProduct(ZETA_DRONE, 4, TechLevel.ONE, ProductClass.OTHER));
    }

    @Test
    void aProductSaysWhetherAnInventionJobMakesItsBlueprintAndAPolarizedWeaponIsKnownByItsId() {
        assertThat(sde.productKind(ZETA_FREIGHTER)).contains(new ProductKind(TechLevel.TWO, ProductClass.CAPITAL_SHIP, true));
        assertThat(sde.productKind(POLARIZED)).contains(new ProductKind(TechLevel.TWO, ProductClass.POLARIZED_WEAPON, false));
        assertThat(sde.productKind(ZETA_DRONE)).contains(new ProductKind(TechLevel.ONE, ProductClass.OTHER, false));
        assertThat(sde.marketProductsUnder(List.of(5)))
                .containsExactly(new MarketProduct(POLARIZED, 5, TechLevel.TWO, ProductClass.POLARIZED_WEAPON));
    }

    @Test
    void aProductsBlueprintSaysWhetherNpcsSellIt() {
        assertThat(sde.blueprintOf(HAULER)).contains(new Blueprint(new TypeId(2001), true));
        assertThat(sde.blueprintOf(ZETA_DRONE)).contains(new Blueprint(new TypeId(2022), false));
        assertThat(sde.blueprints()).containsEntry(HAULER, new Blueprint(new TypeId(2001), true))
                .containsEntry(ZETA_DRONE, new Blueprint(new TypeId(2022), false)).doesNotContainKey(TRITANIUM);
        // Tritanium is mined
        assertThat(sde.blueprintOf(TRITANIUM)).isEmpty();
    }

    @Test
    void theMarketTreeHasEveryBranchWithTheOneItIsIn() {
        assertThat(sde.marketGroups()).containsExactlyInAnyOrder(new MarketGroup(2, null, "Test Goods"),
                new MarketGroup(1, 2, "Test Branch"), new MarketGroup(3, 2, "Empty Branch"),
                new MarketGroup(4, null, "Other Goods"), new MarketGroup(5, null, "Sleeper Goods"));
    }

    @Test
    void aBranchGivesTheProductsListedAnywhereBelowIt() {
        var expected = new MarketProduct[] {
                new MarketProduct(HAULER, 1, TechLevel.ONE, ProductClass.OTHER),
                new MarketProduct(COMPONENT, 1, TechLevel.ONE, ProductClass.OTHER)};

        // Tritanium is listed there too, but no blueprint makes it
        assertThat(sde.marketProductsUnder(List.of(2))).containsExactly(expected);
        assertThat(sde.marketProductsUnder(List.of(1))).containsExactly(expected);
        // chosen twice over, each product is still there once
        assertThat(sde.marketProductsUnder(List.of(1, 2, 2))).containsExactly(expected);
        assertThat(sde.marketProductsUnder(List.of(3, 999))).isEmpty();
        assertThat(sde.marketProductsUnder(List.of())).isEmpty();
    }

    @Test
    void aTypeNoRecipeMakesOrUsesHasNoVolumeHere() {
        assertThat(sde.unitVolume(INDUSTRY)).isEmpty();
    }

    @Test
    void onlyRequiredSkillsThatSaveTimeAreListedAndTheirPercentIsPositive() {
        // the Hauler's blueprint requires Industry, Mechanical Engineering and Nanite Engineering. Industry has no
        // manufactureTimePerLevel (it is the job's base skill), the other two save 2% and 1% a level
        assertThat(sde.timeSkillsOf(HAULER)).extracting(TimeSkill::skill, skill -> skill.percentPerLevel().intValue())
                .containsExactly(org.assertj.core.groups.Tuple.tuple(NANITE, 1), org.assertj.core.groups.Tuple.tuple(MECHANICAL, 2));
        assertThat(sde.timeSkillsOf(HAULER)).extracting(TimeSkill::skill).doesNotContain(INDUSTRY);
    }

    @Test
    void aBlueprintThatRequiresOnlyIndustryHasNoTimeSkillsAndAnUnknownProductHasNone() {
        assertThat(sde.timeSkillsOf(COMPONENT)).isEmpty();
        assertThat(sde.timeSkillsOf(new TypeId(999_999))).isEmpty();
        assertThat(sde.timeSkillsOf(SECOND_SHIP)).extracting(TimeSkill::percentPerLevel)
                .allSatisfy(percent -> assertThat(percent).isEqualByComparingTo(BigDecimal.ONE));
    }
}
