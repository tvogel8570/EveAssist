package com.eveassist.industry.internal.analysis.domain;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.eveassist.industry.internal.analysis.domain.ItemWarning.Kind;
import com.eveassist.industry.internal.costing.domain.FacilityTerms;
import com.eveassist.industry.internal.costing.domain.PartsMode;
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
    void anInventedPartIsBoughtAndAnInventedCapitalPartIsBuiltAtItsEfficiency() {
        recipes.put(PRODUCT, new Recipe(PRODUCT, 1, 600, List.of(new RecipeMaterial(PART, 10))));
        recipes.put(PART, new Recipe(PART, 1, 100, List.of(new RecipeMaterial(ORE, 10))));
        materialPrices.put(PART, new BigDecimal("1000"));
        parts = PartsMode.BUILD;
        kinds.put(PART, kind(TechLevel.TWO, ProductClass.OTHER));

        var bought = evaluate();
        assertThat(bought.parts().bought()).containsExactly(PART);
        is(bought.costPerUnit(), "9000");

        kinds.put(PART, kind(TechLevel.TWO, ProductClass.CAPITAL_PART));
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
        recipes.put(PRODUCT, new Recipe(PRODUCT, 1, 600, List.of(new RecipeMaterial(PART, 10))));
        // an adjusted price of nothing, so that its lack is not what the item says
        adjusted.put(PART, BigDecimal.ZERO);
        recipes.put(PART, new Recipe(PART, 1, 100, List.of(new RecipeMaterial(ORE, 10))));
        kinds.put(PART, kind(TechLevel.TWO, ProductClass.CAPITAL_PART));
        offers.put(PART, BlueprintOffer.UNOBTAINABLE);
        parts = PartsMode.BUILD;

        var result = evaluate();

        assertThat(result.parts().built()).containsExactly(PART);
        assertThat(result.warnings()).isEmpty();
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
}
