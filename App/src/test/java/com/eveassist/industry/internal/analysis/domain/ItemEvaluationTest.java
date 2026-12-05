package com.eveassist.industry.internal.analysis.domain;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.eveassist.industry.internal.analysis.domain.ItemWarning.Kind;
import com.eveassist.industry.internal.costing.domain.FacilityAnswer;
import com.eveassist.industry.internal.costing.domain.FacilityTerms;
import com.eveassist.industry.internal.costing.domain.PartsMode;
import com.eveassist.industry.internal.costing.domain.ResearchAnswers;
import com.eveassist.industry.internal.project.domain.PriceSide;
import com.eveassist.industry.internal.project.domain.ProjectBuilder;
import com.eveassist.sde.ProductClass;
import com.eveassist.sde.ProductKind;
import com.eveassist.sde.Recipe;
import com.eveassist.sde.RecipeMaterial;
import com.eveassist.sde.TechLevel;
import com.eveassist.sde.TimeSkill;
import com.eveassist.sde.TypeId;
import java.math.BigDecimal;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import org.junit.jupiter.api.Test;

class ItemEvaluationTest {

    private static final TypeId PRODUCT = new TypeId(1);
    private static final TypeId PART = new TypeId(2);
    private static final TypeId ORE = new TypeId(10);
    private static final TypeId SKILL = new TypeId(100);

    private final Map<TypeId, Recipe> recipes = new HashMap<>(Map.of(PRODUCT,
            new Recipe(PRODUCT, 1, 600, List.of(new RecipeMaterial(ORE, 100)))));
    private final Map<TypeId, ProductKind> kinds = new HashMap<>(Map.of(PRODUCT, kind(TechLevel.ONE, ProductClass.OTHER)));
    private final Map<TypeId, BigDecimal> materialPrices = new HashMap<>(Map.of(ORE, new BigDecimal("5")));
    private final Map<TypeId, BigDecimal> salePrices = new HashMap<>(Map.of(PRODUCT, new BigDecimal("600")));
    private final Map<TypeId, BigDecimal> adjusted = new HashMap<>(Map.of(ORE, new BigDecimal("4")));
    private final Map<TypeId, BigDecimal> volumes = new HashMap<>(Map.of(ORE, new BigDecimal("0.01"), PRODUCT, BigDecimal.TEN));
    private Optional<FacilityTerms> facility = Optional.of(FacilityTerms.NONE);
    private ProjectBuilder builder = ProjectBuilder.NONE;
    private BigDecimal hauling = BigDecimal.ZERO;
    private PartsMode parts = PartsMode.CHEAPEST;
    private Fees fees = fees("3.5", "1.5", "0");
    private final Map<TypeId, BlueprintOffer> offers = new HashMap<>();

    /** An item whose blueprint is invented only at Tech II, as in the game but for the few that cannot be. */
    private static ProductKind kind(TechLevel level, ProductClass productClass) {
        return new ProductKind(level, productClass, level == TechLevel.TWO);
    }

    private static Fees fees(String tax, String broker, String flat) {
        return new Fees(new BigDecimal(tax), new BigDecimal(broker), new BigDecimal(flat));
    }

    private ItemResult evaluate() {
        var settings = new AnalysisSettings(null, builder, hauling, PriceSide.SELL, parts, SellingBasis.SELL_ORDER, fees);
        return new ItemEvaluation(settings, facility, new ItemEvaluation.Inputs(
                type -> Optional.ofNullable(recipes.get(type)), type -> Optional.ofNullable(kinds.get(type)),
                type -> type.equals(PRODUCT) ? List.of(new TimeSkill(SKILL, new BigDecimal("2"))) : List.of(),
                type -> Optional.ofNullable(materialPrices.get(type)), type -> Optional.ofNullable(salePrices.get(type)),
                type -> Optional.ofNullable(adjusted.get(type)), type -> Optional.ofNullable(volumes.get(type)),
                type -> offers.getOrDefault(type, BlueprintOffer.MARKET)))
                .evaluate(PRODUCT);
    }

    private static void is(BigDecimal actual, String expected) {
        assertThat(actual).isEqualByComparingTo(expected);
    }

    @Test
    void costsTenRunsAndTakesTheFeesFromTheSale() {
        var result = evaluate();

        // ME 10 on 10 runs of 100 ore: 900 ore at 5 is 4,500, 450 a unit. 600 less 5% is 570
        assertThat(result.runs()).isEqualTo(10);
        assertThat(result.units()).isEqualTo(10);
        is(result.costPerUnit(), "450");
        is(result.salePrice(), "600");
        is(result.profitPerUnit(), "120");
        is(result.marginPercent(), "20");
        // 600 seconds, 10 runs, TE 20
        assertThat(result.seconds()).isEqualTo(4800);
        assertThat(result.warnings()).isEmpty();
    }

    @Test
    void theTaxAndBrokerFeeComeOutOfTheSaleAsTyped() {
        fees = fees("3.5", "0", "0");
        is(evaluate().profitPerUnit(), "129");
        is(evaluate().marginPercent(), "21.5");

        fees = fees("0", "0", "0");
        is(evaluate().profitPerUnit(), "150");
        is(evaluate().marginPercent(), "25");
    }

    @Test
    void aFlatFeeIsPaidOnceForTheBatchAndSharedByItsUnits() {
        fees = fees("0", "0", "1000");

        var result = evaluate();

        // 1,000 over 10 units is 100 each: 600 less 100 less 450. The cost of building is not changed by it
        is(result.profitPerUnit(), "50");
        assertThat(result.marginPercent()).isEqualByComparingTo("8.333333");
        is(result.costPerUnit(), "450");

        // a capital ship's batch is one run, so it carries all of it
        kinds.put(PRODUCT, kind(TechLevel.ONE, ProductClass.CAPITAL_SHIP));
        is(evaluate().profitPerUnit(), "-860");
    }

    @Test
    void theBuildersSkillsShortenTheJobs() {
        builder = new ProjectBuilder(5, 0, BigDecimal.ZERO, Map.of(SKILL, 5));

        // 4,800 less 20% for Industry V and less 10% for the product's skill at V
        assertThat(evaluate().seconds()).isEqualTo(3456);
    }

    @Test
    void haulingAndTheInstallCostArePartOfTheCost() {
        hauling = new BigDecimal("100");
        var zero = BigDecimal.ZERO;
        facility = Optional.of(new FacilityTerms(zero, zero, zero, zero, zero, new BigDecimal("5"), zero, zero));

        // hauled: 900 ore of 0.01 and 10 products of 10, 109 m3 for 10,900. Install: 5% of 4 x 100 x 10, so 200
        is(evaluate().costPerUnit(), "1560");
    }

    @Test
    void withNoFacilityItSaysSo() {
        facility = Optional.empty();

        assertThat(evaluate().warnings()).containsExactly(new ItemWarning(Kind.NO_FACILITY, PRODUCT));
        is(evaluate().costPerUnit(), "450");
    }

    @Test
    void anUnpricedMaterialLeavesNoFigureThatWouldLeaveItOut() {
        materialPrices.clear();

        var result = evaluate();

        assertThat(result.costPerUnit()).isNull();
        assertThat(result.profitPerUnit()).isNull();
        assertThat(result.marginPercent()).isNull();
        is(result.salePrice(), "600");
        assertThat(result.warnings()).containsExactly(new ItemWarning(Kind.UNPRICED_MATERIAL, ORE));
    }

    @Test
    void anItemThatCannotBeSoldHasACostAndNoMargin() {
        salePrices.clear();
        var without = evaluate();
        salePrices.put(PRODUCT, BigDecimal.ZERO);
        var atNothing = evaluate();

        for (var result : List.of(without, atNothing)) {
            is(result.costPerUnit(), "450");
            assertThat(result.salePrice()).isNull();
            assertThat(result.profitPerUnit()).isNull();
            assertThat(result.marginPercent()).isNull();
            assertThat(result.warnings()).containsExactly(new ItemWarning(Kind.NO_SALE_PRICE, PRODUCT));
        }
    }

    @Test
    void aCapitalShipIsOneRunAtItsOwnEfficiency() {
        kinds.put(PRODUCT, kind(TechLevel.ONE, ProductClass.CAPITAL_SHIP));

        var result = evaluate();

        // ME 8 on one run of 100 ore: 92 ore; TE 8 on 600 seconds
        assertThat(result.runs()).isEqualTo(1);
        is(result.costPerUnit(), "460");
        assertThat(result.seconds()).isEqualTo(552);
    }

    @Test
    void aTechTwoCapitalPartIsBuiltFromAnOriginalAtItsEfficiency() {
        recipes.put(PRODUCT, new Recipe(PRODUCT, 1, 600, List.of(new RecipeMaterial(PART, 10))));
        recipes.put(PART, new Recipe(PART, 1, 100, List.of(new RecipeMaterial(ORE, 10))));
        materialPrices.put(PART, new BigDecimal("1000"));
        parts = PartsMode.BUILD;
        // no capital part's blueprint is invented (none of the SDE's 65, 2026-12-04)
        kinds.put(PART, new ProductKind(TechLevel.TWO, ProductClass.CAPITAL_PART, false));
        var built = evaluate();
        // 90 parts at ME 10 use 810 ore at 5, over 10 products
        assertThat(built.parts().built()).containsExactly(PART);
        is(built.costPerUnit(), "405");
    }

    @Test
    void aBlueprintFromAContractIsChargedByTheRunAndCostedAsACopyOfNoEfficiency() {
        offers.put(PRODUCT, BlueprintOffer.contract(new BigDecimal("30")));

        var result = evaluate();

        // ME 0: 1,000 ore at 5 is 5,000, and 10 runs of the copy at 30 is 300. TE 0: 6,000 seconds
        is(result.costPerUnit(), "530");
        assertThat(result.seconds()).isEqualTo(6000);
        assertThat(result.warnings()).containsExactly(new ItemWarning(Kind.CONTRACT_BLUEPRINT, PRODUCT));
    }

    @Test
    void anItemWhoseBlueprintCannotBeBoughtIsCostedWithoutOneAndSaysSo() {
        offers.put(PRODUCT, BlueprintOffer.UNOBTAINABLE);

        var result = evaluate();

        is(result.costPerUnit(), "450");
        assertThat(result.warnings()).containsExactly(new ItemWarning(Kind.UNOBTAINABLE_BLUEPRINT, PRODUCT));
    }

    @Test
    void aPartWhoseBlueprintCannotBeBoughtIsBoughtAndAContractsPartIsBuiltAtItsPrice() {
        recipes.put(PRODUCT, new Recipe(PRODUCT, 1, 600, List.of(new RecipeMaterial(PART, 10))));
        // an adjusted price of nothing, so that its lack is not what the item says
        adjusted.put(PART, BigDecimal.ZERO);
        recipes.put(PART, new Recipe(PART, 1, 100, List.of(new RecipeMaterial(ORE, 10))));
        kinds.put(PART, kind(TechLevel.ONE, ProductClass.OTHER));
        materialPrices.put(PART, new BigDecimal("1000"));
        parts = PartsMode.BUILD;
        offers.put(PART, BlueprintOffer.UNOBTAINABLE);

        var bought = evaluate();
        assertThat(bought.parts().bought()).containsExactly(PART);
        // nothing is said of a blueprint that is not used
        assertThat(bought.warnings()).isEmpty();

        offers.put(PART, BlueprintOffer.contract(new BigDecimal("2")));
        var built = evaluate();

        // 90 parts at ME 0 use 900 ore at 5 and 90 runs of the copy at 2, over 10 products
        assertThat(built.parts().built()).containsExactly(PART);
        is(built.costPerUnit(), "468");
        assertThat(built.warnings()).containsExactly(new ItemWarning(Kind.CONTRACT_BLUEPRINT, PART));
    }

    @Test
    void theRuleAboutBlueprintsDoesNotLookAtInventedItems() {
        inventedPart();
        // what the rule would say of a Tech II blueprint that cannot be invented
        offers.put(PART, BlueprintOffer.UNOBTAINABLE);
        parts = PartsMode.BUILD;

        var result = evaluateInvented(research(NO_FEES, NO_FEES));

        assertThat(result.parts().built()).containsExactly(PART);
        assertThat(result.warnings()).extracting(ItemWarning::kind).doesNotContain(ItemWarning.Kind.UNOBTAINABLE_BLUEPRINT);
    }

    @Test
    void aTechTwoItemThatCannotBeInventedIsChargedForItsContractBlueprint() {
        kinds.put(PRODUCT, new ProductKind(TechLevel.TWO, ProductClass.POLARIZED_WEAPON, false));
        offers.put(PRODUCT, BlueprintOffer.contract(new BigDecimal("30")));

        var result = evaluate();

        // as a level one item's copy: ME 0, 1,000 ore at 5, and 10 runs at 30, over 10 units
        is(result.costPerUnit(), "530");
        assertThat(result.warnings()).containsExactly(new ItemWarning(Kind.CONTRACT_BLUEPRINT, PRODUCT));
    }

    @Test
    void anEarlierContractPriceIsChargedAsACurrentOneAndSaidToBeEarlier() {
        kinds.put(PRODUCT, new ProductKind(TechLevel.TWO, ProductClass.POLARIZED_WEAPON, false));
        offers.put(PRODUCT, BlueprintOffer.earlierContract(new BigDecimal("30"), java.time.Instant.parse("2026-11-01T00:00:00Z")));

        var result = evaluate();

        is(result.costPerUnit(), "530");
        assertThat(result.seconds()).isEqualTo(6000);
        assertThat(result.warnings()).containsExactly(new ItemWarning(Kind.CONTRACT_BLUEPRINT, PRODUCT),
                new ItemWarning(Kind.EARLIER_CONTRACT_PRICE, PRODUCT));
    }

    @Test
    void onlyAnEarlierContractPriceSaysWhenItWasFound() {
        assertThatThrownBy(() -> new BlueprintOffer(BlueprintOffer.Source.CONTRACT, BigDecimal.ONE, java.time.Instant.EPOCH))
                .isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> new BlueprintOffer(BlueprintOffer.Source.EARLIER_CONTRACT, BigDecimal.ONE, null))
                .isInstanceOf(IllegalArgumentException.class);
    }

    @Test
    void aBlueprintOnlyContractsGiveThatNoneOffersLeavesNoCostOrMarginAndSaysSo() {
        kinds.put(PRODUCT, new ProductKind(TechLevel.TWO, ProductClass.POLARIZED_WEAPON, false));
        offers.put(PRODUCT, BlueprintOffer.NO_CONTRACT_PRICE);

        var result = evaluate();

        assertThat(result.costPerUnit()).isNull();
        assertThat(result.profitPerUnit()).isNull();
        assertThat(result.marginPercent()).isNull();
        assertThat(result.salePrice()).isNotNull();
        assertThat(result.warnings()).containsExactly(new ItemWarning(Kind.UNPRICED_BLUEPRINT, PRODUCT));
    }

    @Test
    void aPartWhoseContractBlueprintHasNoPriceIsBought() {
        recipes.put(PRODUCT, new Recipe(PRODUCT, 1, 600, List.of(new RecipeMaterial(PART, 10))));
        adjusted.put(PART, BigDecimal.ZERO);
        recipes.put(PART, new Recipe(PART, 1, 100, List.of(new RecipeMaterial(ORE, 10))));
        kinds.put(PART, new ProductKind(TechLevel.TWO, ProductClass.OTHER, false));
        materialPrices.put(PART, new BigDecimal("1000"));
        parts = PartsMode.BUILD;
        offers.put(PART, BlueprintOffer.NO_CONTRACT_PRICE);

        var result = evaluate();

        assertThat(result.parts().bought()).containsExactly(PART);
        assertThat(result.warnings()).isEmpty();
        // 9 parts a run at ME 10, bought at 1,000
        is(result.costPerUnit(), "9000");
    }

    private ItemResult evaluateWith(java.util.function.Function<TypeId, FacilityAnswer> answers) {
        var settings = new AnalysisSettings(null, builder, hauling, PriceSide.SELL, parts, SellingBasis.SELL_ORDER, fees);
        return new ItemEvaluation(settings, answers, new ItemEvaluation.Inputs(
                type -> Optional.ofNullable(recipes.get(type)), type -> Optional.ofNullable(kinds.get(type)),
                type -> List.of(), type -> Optional.ofNullable(materialPrices.get(type)), type -> Optional.ofNullable(salePrices.get(type)),
                type -> Optional.ofNullable(adjusted.get(type)), type -> Optional.ofNullable(volumes.get(type)),
                type -> offers.getOrDefault(type, BlueprintOffer.MARKET)))
                .evaluate(PRODUCT);
    }

    @Test
    void aPartTheFacilityDoesNotBuildIsBoughtAndAProductWithAGapHasNoCost() {
        recipes.put(PRODUCT, new Recipe(PRODUCT, 1, 600, List.of(new RecipeMaterial(PART, 10))));
        recipes.put(PART, new Recipe(PART, 1, 100, List.of(new RecipeMaterial(ORE, 10))));
        kinds.put(PART, kind(TechLevel.ONE, ProductClass.OTHER));
        materialPrices.put(PART, new BigDecimal("1000"));
        adjusted.put(PART, BigDecimal.ZERO);
        parts = PartsMode.BUILD;

        var partNotBuilt = evaluateWith(type -> type.equals(PART) ? new FacilityAnswer.NotOffered()
                : new FacilityAnswer.Terms(FacilityTerms.NONE));
        var productGap = evaluateWith(type -> type.equals(PRODUCT) ? new FacilityAnswer.MissingIndex()
                : new FacilityAnswer.Terms(FacilityTerms.NONE));

        assertThat(partNotBuilt.parts().bought()).containsExactly(PART);
        is(partNotBuilt.costPerUnit(), "9000");
        assertThat(productGap.costPerUnit()).isNull();
        assertThat(productGap.marginPercent()).isNull();
        assertThat(productGap.warnings()).contains(new ItemWarning(Kind.MISSING_COST_INDEX, PRODUCT));
    }

    @Test
    void anItemWithNoRecipeCannotBeEvaluated() {
        recipes.clear();

        assertThatThrownBy(this::evaluate).isInstanceOf(java.util.NoSuchElementException.class);
    }

    // Invention: the product's blueprint is invented from one Tech I blueprint, whose product is TECH_ONE
    private static final TypeId TECH_ONE = new TypeId(3);
    private static final TypeId TECH_ONE_BLUEPRINT = new TypeId(201);
    private static final TypeId INVENTED_BLUEPRINT = new TypeId(202);
    private static final TypeId DATACORE = new TypeId(20);
    private static final TypeId DECRYPTOR = new TypeId(30);
    /** +1 run and +2 ME, at ×1.2 the chance, as the Accelerant */
    private static final com.eveassist.sde.Decryptor ACCELERANT = new com.eveassist.sde.Decryptor(DECRYPTOR, new BigDecimal("1.2"), 1, 2, 10);
    private Optional<com.eveassist.industry.internal.costing.domain.InventionCosting.TechOneCopy> techOneCopy =
            Optional.of(new com.eveassist.industry.internal.costing.domain.InventionCosting.TechOneCopy.Copied());

    /** A Tech II product: 100 ore a run, invented with 4 datacores at a 25% base chance into 1-run copies. */
    private void invented() {
        kinds.put(PRODUCT, new ProductKind(TechLevel.TWO, ProductClass.OTHER, true));
        recipes.put(TECH_ONE, new Recipe(TECH_ONE, 1, 600, List.of(new RecipeMaterial(ORE, 10))));
        materialPrices.put(DATACORE, new BigDecimal("100"));
        materialPrices.put(DECRYPTOR, new BigDecimal("600"));
    }

    /** The type whose blueprint the invention recipe invents: the product, or a part of it. */
    private TypeId inventedType = PRODUCT;

    private ItemResult evaluateInvented(ResearchAnswers research) {
        var settings = new AnalysisSettings(null, builder, hauling, PriceSide.SELL, parts, SellingBasis.SELL_ORDER, fees);
        var invention = new com.eveassist.sde.InventionRecipe(inventedType, INVENTED_BLUEPRINT, List.of(
                new com.eveassist.sde.InventionRecipe.Source(TECH_ONE_BLUEPRINT, List.of(new RecipeMaterial(DATACORE, 4)),
                        new BigDecimal("0.25"), 1, 60000, 4800)));
        var blueprintRecipes = Map.of(TECH_ONE_BLUEPRINT, recipes.get(TECH_ONE), INVENTED_BLUEPRINT, recipes.get(inventedType));
        java.util.function.Function<TypeId, FacilityAnswer> none = type -> new FacilityAnswer.Terms(FacilityTerms.NONE);
        return new ItemEvaluation(settings, none, research, new ItemEvaluation.Inputs(
                type -> Optional.ofNullable(recipes.get(type)), type -> Optional.ofNullable(kinds.get(type)),
                type -> List.of(), type -> Optional.ofNullable(materialPrices.get(type)), type -> Optional.ofNullable(salePrices.get(type)),
                type -> Optional.ofNullable(adjusted.get(type)), type -> Optional.ofNullable(volumes.get(type)),
                type -> offers.getOrDefault(type, BlueprintOffer.MARKET),
                new ItemEvaluation.Inventions(type -> type.equals(inventedType) ? Optional.of(invention) : Optional.empty(),
                        List.of(ACCELERANT), type -> Optional.ofNullable(blueprintRecipes.get(type)), type -> techOneCopy)))
                .evaluate(PRODUCT);
    }

    private static ResearchAnswers research(FacilityAnswer copying, FacilityAnswer invention) {
        return new ResearchAnswers(type -> copying, type -> invention);
    }

    private static final FacilityAnswer NO_FEES = new FacilityAnswer.Terms(FacilityTerms.NONE);

    /**
     * Worked by hand. Skills at V make the chance 25% × (1 + 10/30 + 5/40) = 36.4583%. With no decryptor an attempt is 4
     * datacores, 400, and its copy has 1 run: 400 / 0.364583 = 1,097.14 a run, ME 2, so each of the 10 runs is a job of
     * its own, 98 ore each: 980 ore at 5 is 4,900, and 10,971.43 of copies, 1,587.14 a unit. With the Accelerant at 600
     * an attempt is 1,000 at 43.75% for 2 runs, 1,142.86 a run, ME 4 in 5 jobs of 192 ore, 4,800: 1,622.86 a unit, so no
     * decryptor is kept. At 100 it is 500 an attempt, 571.43 a run: 480 + 571.43 = 1,051.43 a unit, and it is kept.
     */
    @Test
    void anInventedItemIsCostedWithEachDecryptorOrNoneAndTheCheapestIsKept() {
        invented();

        var noDecryptor = evaluateInvented(research(NO_FEES, NO_FEES));

        assertThat(noDecryptor.invented().decryptor()).isNull();
        assertThat(noDecryptor.costPerUnit()).isCloseTo(new BigDecimal("1587.142857"), org.assertj.core.data.Offset.offset(new BigDecimal("0.001")));
        // one copy a job: ten 1-run jobs
        assertThat(noDecryptor.cost().jobs()).hasSize(10).allSatisfy(job -> assertThat(job.job().runs()).isEqualTo(1L));
        assertThat(noDecryptor.warnings()).extracting(ItemWarning::kind).containsExactly(ItemWarning.Kind.INVENTION_ESTIMATED);

        materialPrices.put(DECRYPTOR, new BigDecimal("100"));
        var withAccelerant = evaluateInvented(research(NO_FEES, NO_FEES));

        assertThat(withAccelerant.invented().decryptor()).isEqualTo(ACCELERANT);
        assertThat(withAccelerant.costPerUnit()).isCloseTo(new BigDecimal("1051.428571"), org.assertj.core.data.Offset.offset(new BigDecimal("0.001")));
        assertThat(withAccelerant.cost().jobs()).hasSize(5).allSatisfy(job -> assertThat(job.terms().me()).isEqualTo(4));
    }

    /**
     * Worked by hand, all skills at V and no facility bonus: copying a run is 4,800 s × 0.85 (Advanced Industry) × 0.75
     * (Science) = 3,060 s, inventing 60,000 s × 0.85 = 51,000 s, so an attempt is 54,060 s. Ten runs from 1-run copies at
     * 36.4583% take 27.428571 attempts: 1,482,788.6 s, about 17 days. An item not invented has none.
     */
    @Test
    void theInventionTimeIsTheAttemptsTheRunsNeedTimesAnAttempt() {
        assertThat(evaluate().inventionSeconds()).isNull();
        invented();

        var result = evaluateInvented(research(NO_FEES, NO_FEES));

        assertThat(result.invented().secondsPerAttempt()).isEqualTo(54_060L);
        assertThat(result.inventionSeconds()).isEqualTo(1_482_789L);
    }

    @Test
    void anInventedItemWithNoResearchFacilityHasNoFeesForCopyingOrInventionAndSaysSo() {
        invented();

        var result = evaluateInvented(null);

        assertThat(result.costPerUnit()).isCloseTo(new BigDecimal("1587.142857"), org.assertj.core.data.Offset.offset(new BigDecimal("0.001")));
        assertThat(result.warnings()).extracting(ItemWarning::kind)
                .containsExactly(ItemWarning.Kind.INVENTION_ESTIMATED, ItemWarning.Kind.NO_RESEARCH_FACILITY);
    }

    @Test
    void aGapInTheResearchFacilityLeavesTheItemWithoutACostAndSaysWhich() {
        invented();

        var noInventionIndex = evaluateInvented(research(NO_FEES, new FacilityAnswer.MissingIndex()));
        assertThat(noInventionIndex.costPerUnit()).isNull();
        assertThat(noInventionIndex.warnings()).extracting(ItemWarning::kind).contains(ItemWarning.Kind.INVENTION_MISSING_INDEX);

        var noCopying = evaluateInvented(research(new FacilityAnswer.NotOffered(), NO_FEES));
        assertThat(noCopying.costPerUnit()).isNull();
        assertThat(noCopying.warnings()).extracting(ItemWarning::kind).contains(ItemWarning.Kind.COPYING_NOT_OFFERED);

        // a Tech I copy bought from contracts is not copied, so copying does not matter, and the copy is a rough price
        techOneCopy = Optional.of(new com.eveassist.industry.internal.costing.domain.InventionCosting.TechOneCopy.Bought(new BigDecimal("50")));
        var bought = evaluateInvented(research(new FacilityAnswer.NotOffered(), NO_FEES));
        assertThat(bought.costPerUnit()).isNotNull();
        assertThat(bought.warnings()).contains(new ItemWarning(ItemWarning.Kind.CONTRACT_BLUEPRINT, TECH_ONE))
                .extracting(ItemWarning::kind).doesNotContain(ItemWarning.Kind.COPYING_NOT_OFFERED);
    }

    @Test
    void anInventedItemWithNoTechOneCopyIsUnobtainableAndOneWithAnUnpricedDatacoreHasNoCost() {
        invented();
        techOneCopy = Optional.empty();

        assertThat(evaluateInvented(research(NO_FEES, NO_FEES)).warnings())
                .contains(new ItemWarning(ItemWarning.Kind.UNOBTAINABLE_BLUEPRINT, PRODUCT));

        techOneCopy = Optional.of(new com.eveassist.industry.internal.costing.domain.InventionCosting.TechOneCopy.Copied());
        materialPrices.remove(DATACORE);
        var unpriced = evaluateInvented(research(NO_FEES, NO_FEES));

        assertThat(unpriced.costPerUnit()).isNull();
        assertThat(unpriced.warnings()).contains(new ItemWarning(ItemWarning.Kind.UNPRICED_MATERIAL, DATACORE));
    }

    // Step 5: a part whose blueprint is invented, built from invented copies when that is cheaper

    /** A level one product of one part a run, the part invented as the product above is: 100 ore a run, 1-run copies. */
    private void inventedPart() {
        recipes.put(PRODUCT, new Recipe(PRODUCT, 1, 600, List.of(new RecipeMaterial(PART, 1))));
        recipes.put(PART, new Recipe(PART, 1, 600, List.of(new RecipeMaterial(ORE, 100))));
        kinds.put(PART, new ProductKind(TechLevel.TWO, ProductClass.OTHER, true));
        recipes.put(TECH_ONE, new Recipe(TECH_ONE, 1, 600, List.of(new RecipeMaterial(ORE, 10))));
        materialPrices.put(DATACORE, new BigDecimal("100"));
        materialPrices.put(DECRYPTOR, new BigDecimal("100"));
        adjusted.put(PART, BigDecimal.ZERO);
        inventedType = PART;
    }

    /**
     * Worked by hand, no fees: with no decryptor a part is 98 ore, 490, and 1,097.14 of a 1-run copy, 1,587.14; with the
     * Accelerant at 100, a job of 2 runs is 192 ore, 480 a part, and 571.43 of a copy, 1,051.43. At 2,000 on the market the
     * part is built by the Accelerant way: the product's 10 runs need 10 parts, in 5 jobs of one 2-run copy each.
     */
    @Test
    void anInventedPartIsBuiltFromInventedCopiesByItsCheapestWayWhenThatIsCheaperThanBuyingIt() {
        inventedPart();
        materialPrices.put(PART, new BigDecimal("2000"));

        var result = evaluateInvented(research(NO_FEES, NO_FEES));

        assertThat(result.parts().built()).containsExactly(PART);
        assertThat(result.inventedParts()).singleElement().satisfies(part -> {
            assertThat(part.part()).isEqualTo(PART);
            assertThat(part.copy().decryptor()).isEqualTo(ACCELERANT);
            assertThat(part.runs()).isEqualTo(10L);
        });
        var partJobs = result.cost().jobs().stream().filter(job -> job.job().product().equals(PART)).toList();
        assertThat(partJobs).hasSize(5).allSatisfy(job -> {
            assertThat(job.job().runs()).isEqualTo(2L);
            assertThat(job.terms().me()).isEqualTo(4);
        });
        // 5 jobs of 192 ore at 5 and 10 runs of copies at 571.43: 10,514.29 for 10 products
        assertThat(result.costPerUnit()).isCloseTo(new BigDecimal("1051.428571"), org.assertj.core.data.Offset.offset(new BigDecimal("0.001")));
        assertThat(result.warnings()).contains(new ItemWarning(ItemWarning.Kind.INVENTION_ESTIMATED, PART));
        // the part's copies take time to invent; the product itself is not invented
        assertThat(result.invented()).isNull();
        assertThat(result.inventionSeconds()).isPositive();
    }

    @Test
    void anInventedPartIsBoughtWhenTheMarketIsCheaperOrTheResearchFacilityCannotInventIt() {
        inventedPart();
        materialPrices.put(PART, new BigDecimal("1000"));

        var cheaper = evaluateInvented(research(NO_FEES, NO_FEES));
        assertThat(cheaper.parts().bought()).containsExactly(PART);
        assertThat(cheaper.inventedParts()).isEmpty();
        assertThat(cheaper.inventionSeconds()).isNull();

        materialPrices.put(PART, new BigDecimal("2000"));
        var noIndex = evaluateInvented(research(NO_FEES, new FacilityAnswer.MissingIndex()));
        assertThat(noIndex.parts().bought()).containsExactly(PART);
        // the gap is not the item's: it is bought, and has a cost
        assertThat(noIndex.costPerUnit()).isNotNull();
        assertThat(noIndex.warnings()).extracting(ItemWarning::kind).doesNotContain(ItemWarning.Kind.INVENTION_MISSING_INDEX);
    }
}
