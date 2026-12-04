package com.eveassist.industry.internal.costing.domain;

import static org.assertj.core.api.Assertions.assertThat;

import com.eveassist.sde.Recipe;
import com.eveassist.sde.RecipeMaterial;
import com.eveassist.sde.TypeId;
import java.math.BigDecimal;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import org.junit.jupiter.api.Test;

class PartChoiceTest {

    private static final TypeId PRODUCT = new TypeId(1);
    private static final TypeId PLATE = new TypeId(2);
    private static final TypeId FRAME = new TypeId(3);
    private static final TypeId BOLT = new TypeId(4);
    private static final TypeId ORE = new TypeId(10);

    private final Map<TypeId, Recipe> recipes = new HashMap<>();
    private final Map<TypeId, BigDecimal> prices = new HashMap<>();
    private final Map<TypeId, BigDecimal> adjusted = new HashMap<>();
    private final Map<TypeId, JobTerms> terms = new HashMap<>();
    private final Map<TypeId, BigDecimal> blueprintCosts = new HashMap<>();
    private int me;
    private FacilityTerms facility = FacilityTerms.NONE;

    private void recipe(TypeId product, Object... materialsAndQuantities) {
        var materials = new java.util.ArrayList<RecipeMaterial>();
        for (int i = 0; i < materialsAndQuantities.length; i += 2) {
            materials.add(new RecipeMaterial((TypeId) materialsAndQuantities[i], ((Number) materialsAndQuantities[i + 1]).longValue()));
        }
        recipes.put(product, new Recipe(product, 1, 600, materials));
    }

    private void price(TypeId type, String price) {
        prices.put(type, new BigDecimal(price));
    }

    private PartChoice choice() {
        return PartChoice.withOneWay(type -> Optional.ofNullable(recipes.get(type)), type -> Optional.ofNullable(prices.get(type)),
                type -> Optional.ofNullable(adjusted.get(type)),
                type -> terms.containsKey(type) ? Optional.ofNullable(terms.get(type)).map(PartChoice.Build::of)
                        : Optional.of(new PartChoice.Build(new JobTerms(me, 0, facility, BuilderTerms.NONE),
                                blueprintCosts.getOrDefault(type, BigDecimal.ZERO))));
    }

    private PartChoice.Parts cheapest() {
        return choice().partsOf(PRODUCT, PartsMode.CHEAPEST);
    }

    private static PartChoice.Parts parts(Set<TypeId> bought, Set<TypeId> built) {
        return new PartChoice.Parts(bought, built);
    }

    /** The product is made of plates and frames, a frame of bolts, and plates and bolts of ore. */
    private void tree() {
        recipe(PRODUCT, PLATE, 2, FRAME, 1, ORE, 5);
        recipe(PLATE, ORE, 10);
        recipe(FRAME, BOLT, 4);
        recipe(BOLT, ORE, 1);
    }

    @Test
    void buyingTakesTheProductsOwnPartsAndGoesNoFurther() {
        tree();

        assertThat(choice().partsOf(PRODUCT, PartsMode.BUY)).isEqualTo(parts(Set.of(PLATE, FRAME), Set.of()));
    }

    @Test
    void buildingBuildsEveryPartDownToWhatHasNoRecipe() {
        tree();

        assertThat(choice().partsOf(PRODUCT, PartsMode.BUILD)).isEqualTo(parts(Set.of(), Set.of(PLATE, FRAME, BOLT)));
    }

    @Test
    void cheapestBuildsWhereBuildingCostsLessAndBuysWhereItDoesNot() {
        tree();
        price(ORE, "1");
        price(PLATE, "11");
        // 4 bolts at 1 each to build: the frame costs 4 to build
        price(FRAME, "3");
        price(BOLT, "2");

        assertThat(cheapest()).isEqualTo(parts(Set.of(FRAME), Set.of(PLATE)));

        price(FRAME, "5");
        assertThat(cheapest()).isEqualTo(parts(Set.of(), Set.of(PLATE, FRAME, BOLT)));
    }

    @Test
    void theInstallCostCountsAgainstBuilding() {
        recipe(PRODUCT, PLATE, 1);
        recipe(PLATE, ORE, 10);
        price(ORE, "1");
        price(PLATE, "20");
        assertThat(cheapest().built()).containsExactly(PLATE);

        // an index of 10% on an item value of 100 a unit adds 10 for each unit, 20 in all: no longer under the price
        adjusted.put(ORE, new BigDecimal("10"));
        var zero = BigDecimal.ZERO;
        facility = new FacilityTerms(zero, zero, zero, zero, zero, BigDecimal.TEN, zero, zero);

        assertThat(cheapest().bought()).containsExactly(PLATE);
    }

    @Test
    void whatItsBlueprintCostsARunCountsAgainstBuilding() {
        recipe(PRODUCT, PLATE, 1);
        recipe(PLATE, ORE, 10);
        price(ORE, "1");
        price(PLATE, "20");
        blueprintCosts.put(PLATE, new BigDecimal("9"));
        // 10 of ore and 9 of blueprint a plate
        assertThat(cheapest().built()).containsExactly(PLATE);

        blueprintCosts.put(PLATE, new BigDecimal("11"));

        assertThat(cheapest().bought()).containsExactly(PLATE);
    }

    @Test
    void thePartsEfficiencyAndABatchOfAHundredRunsDecide() {
        recipe(PRODUCT, PLATE, 1);
        recipe(PLATE, ORE, 3);
        price(ORE, "1");
        price(PLATE, "2.9");
        assertThat(cheapest().bought()).containsExactly(PLATE);

        // 100 runs at ME 10 use 270 ore, 2.70 a plate. One run would still use 3
        me = 10;

        assertThat(cheapest().built()).containsExactly(PLATE);
    }

    @Test
    void aPartWithNoPriceIsBuiltEvenWhenItsMaterialsHaveNoneEither() {
        recipe(PRODUCT, PLATE, 1);
        recipe(PLATE, ORE, 10);

        assertThat(cheapest().built()).containsExactly(PLATE);
    }

    @Test
    void aPartWithAPriceIsBoughtWhenWhatItIsBuiltFromCannotBePriced() {
        recipe(PRODUCT, PLATE, 1);
        recipe(PLATE, ORE, 10);
        price(PLATE, "1000000");

        assertThat(cheapest().bought()).containsExactly(PLATE);
    }

    @Test
    void aPartThatCannotBeBuiltIsBoughtWhateverTheMode() {
        tree();
        terms.put(FRAME, null);
        price(ORE, "1");

        assertThat(choice().partsOf(PRODUCT, PartsMode.BUILD)).isEqualTo(parts(Set.of(FRAME), Set.of(PLATE)));
        assertThat(cheapest()).isEqualTo(parts(Set.of(FRAME), Set.of(PLATE)));
    }

    @Test
    void recipesThatLeadBackToEachOtherEndInBuying() {
        recipe(PRODUCT, PLATE, 1);
        recipe(PLATE, FRAME, 1);
        recipe(FRAME, PLATE, 1, PRODUCT, 1);
        price(PLATE, "100");
        price(FRAME, "1");
        price(PRODUCT, "1");

        assertThat(cheapest().bought()).isNotEmpty();
        assertThat(choice().partsOf(PRODUCT, PartsMode.BUILD).built()).contains(PLATE, FRAME);
    }

    @Test
    void oneInstanceGivesEveryProductTheSameAnswerForAPart() {
        tree();
        price(ORE, "1");
        price(PLATE, "11");
        price(FRAME, "3");
        var shared = choice();

        var first = shared.partsOf(PRODUCT, PartsMode.CHEAPEST);

        assertThat(shared.partsOf(PRODUCT, PartsMode.CHEAPEST)).isEqualTo(first);
    }

    /** A part with several ways to be built, as an invented part has one for each decryptor option (step 5). */
    private PartChoice withWays(java.util.List<PartChoice.Build> ways) {
        return new PartChoice(type -> Optional.ofNullable(recipes.get(type)), type -> Optional.ofNullable(prices.get(type)),
                type -> Optional.ofNullable(adjusted.get(type)), type -> type.equals(PLATE) ? ways : java.util.List.of());
    }

    /**
     * A way's largest job is the job its estimate is costed at: a plate of 10 ore at ME 2 uses 10 ore in a job of one run,
     * but 9.8 a run in the batch of 100. At 9.9 on the market, a way of 1-run copies buys the plate, and a way with no
     * limit builds it.
     */
    @Test
    void aWaysLargestJobIsTheJobItsEstimateIsCostedAt() {
        recipe(PRODUCT, PLATE, 1);
        recipe(PLATE, ORE, 10);
        price(ORE, "1");
        price(PLATE, "9.9");
        var terms = new JobTerms(2, 0, FacilityTerms.NONE, BuilderTerms.NONE);

        assertThat(withWays(java.util.List.of(new PartChoice.Build(terms, BigDecimal.ZERO, 1L))).partsOf(PRODUCT, PartsMode.CHEAPEST).bought())
                .containsExactly(PLATE);
        assertThat(withWays(java.util.List.of(new PartChoice.Build(terms, BigDecimal.ZERO))).partsOf(PRODUCT, PartsMode.CHEAPEST).built())
                .containsExactly(PLATE);
    }

    @Test
    void theCheapestOfSeveralWaysIsComparedAndIsTheWayThePartIsBuiltBy() {
        recipe(PRODUCT, PLATE, 1);
        recipe(PLATE, ORE, 10);
        price(ORE, "1");
        price(PLATE, "12");
        var dearer = new PartChoice.Build(new JobTerms(0, 0, FacilityTerms.NONE, BuilderTerms.NONE), new BigDecimal("3"));
        var cheaper = new PartChoice.Build(new JobTerms(0, 0, FacilityTerms.NONE, BuilderTerms.NONE), BigDecimal.ONE);
        var choice = withWays(java.util.List.of(dearer, cheaper));

        // 10 ore and 1 of blueprint is 11, under the 12 of the market, which 13 by the dearer way is not
        assertThat(choice.partsOf(PRODUCT, PartsMode.CHEAPEST).built()).containsExactly(PLATE);
        assertThat(choice.wayOf(PLATE)).containsSame(cheaper);
    }
}
