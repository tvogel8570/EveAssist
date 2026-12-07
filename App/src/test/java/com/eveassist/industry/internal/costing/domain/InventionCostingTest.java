package com.eveassist.industry.internal.costing.domain;

import static org.assertj.core.api.Assertions.assertThat;

import com.eveassist.sde.Decryptor;
import com.eveassist.sde.InventionRecipe;
import com.eveassist.sde.Recipe;
import com.eveassist.sde.RecipeMaterial;
import com.eveassist.sde.TypeId;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import org.junit.jupiter.api.Test;

/**
 * Against the developer's readings in the game on 2026-12-02 (requirements, Costing components, I1 to I3): a Phobos
 * invented from a Thorax copy in the Dodenvale Azbel, with no decryptor and with an Attainment Decryptor, and a Damage
 * Control II with an Augmentation Decryptor. The character has every skill at V.
 */
class InventionCostingTest {

    private static final TypeId THORAX_BLUEPRINT = new TypeId(941);
    private static final TypeId PHOBOS_BLUEPRINT = new TypeId(12000);
    private static final TypeId DAMAGE_CONTROL_I_BLUEPRINT = new TypeId(2047);
    private static final TypeId DAMAGE_CONTROL_II_BLUEPRINT = new TypeId(2049);
    private static final TypeId STARSHIP_DATACORE = new TypeId(20410);
    private static final TypeId PHYSICS_DATACORE = new TypeId(20171);
    /** One material standing for each product's materials, its adjusted price their value. */
    private static final TypeId PHOBOS_VALUE = new TypeId(1);
    private static final TypeId THORAX_VALUE = new TypeId(2);
    private static final TypeId DAMAGE_CONTROL_II_VALUE = new TypeId(3);

    private static final Decryptor ATTAINMENT = new Decryptor(new TypeId(34201), new BigDecimal("1.8"), 4, -1, 4);
    private static final Decryptor AUGMENTATION = new Decryptor(new TypeId(34203), new BigDecimal("0.6"), 9, -2, 2);

    /**
     * The Azbel: 20% off time, 4% off the job fee, the SCC's 4% and no tax. For invention no rig applies, and its index,
     * 1.94502%, is the hover's index line over its job cost base (71,128 / 3,656,932). For copying its Standup L-Set
     * Blueprint Copy Optimization I takes 20% off the time and 10% off the fee, and the index is 3.72851% (C2).
     */
    private static final FacilityTerms INVENTION_TERMS = new FacilityTerms(BigDecimal.ZERO, BigDecimal.ZERO,
            new BigDecimal("20"), BigDecimal.ZERO, new BigDecimal("4"), new BigDecimal("1.94502"), BigDecimal.ZERO,
            new BigDecimal("4"));
    private static final FacilityTerms COPYING_TERMS = new FacilityTerms(BigDecimal.ZERO, BigDecimal.ZERO,
            new BigDecimal("20"), new BigDecimal("20"), new BigDecimal("4"), new BigDecimal("3.72851"), BigDecimal.ZERO,
            new BigDecimal("4"), new BigDecimal("10"));

    private static final InventionCosting.Terms TERMS = new InventionCosting.Terms(COPYING_TERMS, INVENTION_TERMS,
            InventionCosting.Skills.ALL_FIVE);

    private static final InventionRecipe.Source FROM_THORAX = new InventionRecipe.Source(THORAX_BLUEPRINT,
            List.of(new RecipeMaterial(STARSHIP_DATACORE, 8), new RecipeMaterial(PHYSICS_DATACORE, 8)),
            new BigDecimal("0.26"), 1, 128_100, 9_600);
    private static final InventionRecipe PHOBOS = new InventionRecipe(new TypeId(12010), PHOBOS_BLUEPRINT, List.of(FROM_THORAX));
    private static final InventionRecipe DAMAGE_CONTROL_II = new InventionRecipe(new TypeId(2048), DAMAGE_CONTROL_II_BLUEPRINT,
            List.of(new InventionRecipe.Source(DAMAGE_CONTROL_I_BLUEPRINT, List.of(new RecipeMaterial(PHYSICS_DATACORE, 2)),
                    new BigDecimal("0.34"), 10, 13_800, 720)));

    private final Map<TypeId, Recipe> recipes = new HashMap<>(Map.of(
            // the estimated item values a run, from the cost hovers: the Phobos's (I1), the Thorax's (C2) and the Damage
            // Control II's (I3)
            PHOBOS_BLUEPRINT, new Recipe(new TypeId(12010), 1, 0, List.of(new RecipeMaterial(PHOBOS_VALUE, 1))),
            THORAX_BLUEPRINT, new Recipe(new TypeId(627), 1, 0, List.of(new RecipeMaterial(THORAX_VALUE, 1))),
            DAMAGE_CONTROL_II_BLUEPRINT, new Recipe(new TypeId(2048), 1, 0,
                    List.of(new RecipeMaterial(DAMAGE_CONTROL_II_VALUE, 1))),
            DAMAGE_CONTROL_I_BLUEPRINT, new Recipe(new TypeId(2046), 1, 0, List.of(new RecipeMaterial(THORAX_VALUE, 1)))));
    private final Map<TypeId, BigDecimal> adjusted = Map.of(PHOBOS_VALUE, new BigDecimal("182846600"),
            THORAX_VALUE, new BigDecimal("8776010"), DAMAGE_CONTROL_II_VALUE, new BigDecimal("157700"));
    private final Map<TypeId, BigDecimal> prices = new HashMap<>(Map.of(STARSHIP_DATACORE, new BigDecimal("100000"),
            PHYSICS_DATACORE, new BigDecimal("50000"), ATTAINMENT.type(), new BigDecimal("2400000"),
            AUGMENTATION.type(), new BigDecimal("700000")));
    private final Map<TypeId, InventionCosting.TechOneCopy> copies = new HashMap<>(Map.of(
            THORAX_BLUEPRINT, new InventionCosting.TechOneCopy.Copied(),
            DAMAGE_CONTROL_I_BLUEPRINT, new InventionCosting.TechOneCopy.Copied()));

    private InventionCosting costing() {
        return new InventionCosting(type -> Optional.ofNullable(recipes.get(type)),
                type -> Optional.ofNullable(prices.get(type)), type -> Optional.ofNullable(adjusted.get(type)),
                type -> Optional.ofNullable(copies.get(type)));
    }

    private InventedCopy phobos(Decryptor decryptor) {
        return costing().cost(PHOBOS, FROM_THORAX, Optional.ofNullable(decryptor), TERMS).orElseThrow();
    }

    /** As the window shows a chance: a percent to one decimal. */
    private static String shown(BigDecimal chance) {
        return chance.movePointRight(2).setScale(1, RoundingMode.HALF_UP).toPlainString();
    }

    private static long whole(BigDecimal amount) {
        return amount.setScale(0, RoundingMode.HALF_UP).longValueExact();
    }

    @Test
    void aPhobosWithNoDecryptorIsAsTheGameShowedIt() {
        var copy = phobos(null);

        assertThat(shown(copy.chance())).isEqualTo("37.9");
        assertThat(copy.me()).isEqualTo(2);
        assertThat(copy.te()).isEqualTo(4);
        assertThat(copy.runs()).isEqualTo(1);
        // 1D 00:11:48
        assertThat(copy.inventionSeconds()).isEqualTo(87_108);
        // the cost hover, line by line: the job cost base, the index line, the bonus, the gross, the SCC, the total
        var cost = copy.invention();
        assertThat(whole(cost.estimatedItemValue())).isEqualTo(3_656_932);
        assertThat(whole(cost.jobFee())).isEqualTo(71_128);
        assertThat(whole(cost.structureBonus())).isEqualTo(-2_845);
        assertThat(whole(cost.grossCost())).isEqualTo(68_283);
        assertThat(whole(cost.sccSurcharge())).isEqualTo(146_277);
        assertThat(whole(cost.total())).isEqualTo(214_560);
    }

    @Test
    void anAttainmentDecryptorMultipliesTheChanceAndAddsToTheCopyButChangesNeitherTimeNorCost() {
        var copy = phobos(ATTAINMENT);

        assertThat(shown(copy.chance())).isEqualTo("68.3");
        assertThat(copy.me()).isEqualTo(1);
        assertThat(copy.te()).isEqualTo(8);
        assertThat(copy.runs()).isEqualTo(5);
        assertThat(copy.inventionSeconds()).isEqualTo(87_108);
        assertThat(whole(copy.invention().total())).isEqualTo(214_560);
        assertThat(copy.decryptor()).isEqualTo(ATTAINMENT);
    }

    @Test
    void anAugmentationDecryptorAddsItsRunsToAModulesTen() {
        var source = DAMAGE_CONTROL_II.sources().getFirst();
        var copy = costing().cost(DAMAGE_CONTROL_II, source, Optional.of(AUGMENTATION), TERMS).orElseThrow();

        assertThat(shown(copy.chance())).isEqualTo("29.8");
        assertThat(copy.me()).isZero();
        assertThat(copy.te()).isEqualTo(6);
        assertThat(copy.runs()).isEqualTo(19);
        // 02:36:24
        assertThat(copy.inventionSeconds()).isEqualTo(9_384);
        // the cost hover of I3: a base of 3,154, the index line 61, the bonus -2, the SCC 126, 185 in all
        assertThat(whole(copy.invention().estimatedItemValue())).isEqualTo(3_154);
        assertThat(whole(copy.invention().jobFee())).isEqualTo(61);
        assertThat(whole(copy.invention().sccSurcharge())).isEqualTo(126);
        assertThat(whole(copy.invention().total())).isEqualTo(185);
        // one run of the copy: 720 s x 0.408, as the 200 runs of C1 took 58,752 s
        assertThat(copy.copyingSeconds()).isEqualTo(294);
    }

    @Test
    void aRunCostsAnAttemptOverTheRunsASuccessIsExpectedToGive() {
        var copy = phobos(null);

        // datacores 8 x 100,000 + 8 x 50,000 = 1,200,000
        assertThat(copy.datacores()).isEqualByComparingTo("1200000");
        assertThat(copy.decryptorCost()).isEqualByComparingTo("0");
        // copying one run of the Thorax, a tenth of C2: 2% of 8,776,010 is 175,520.20; the index 3.72851%, less 10% and 4%,
        // and the SCC's 4% of the base: 6,544.288209 x 0.90 x 0.96 + 7,020.808 = 12,675.073013 (C2 showed 126,751 for 10)
        assertThat(copy.techOneCopy().setScale(6, RoundingMode.HALF_UP)).isEqualByComparingTo("12675.073013");
        assertThat(copy.techOneCopyBought()).isFalse();
        // 9,600 s less 20% (structure), 15% (Advanced Industry V), 20% (rig) and 25% (Science V): 3,916.8, as C2's 10 runs
        // took 39,168 s
        assertThat(copy.copyingSeconds()).isEqualTo(3_917);
        // 1,200,000 + 12,675.073013 + 214,560.216434944
        assertThat(copy.perAttempt().setScale(6, RoundingMode.HALF_UP)).isEqualByComparingTo("1427235.289448");
        // over 0.26 x 1.4583... = 0.379166... and 1 run
        assertThat(copy.perRun().setScale(2, RoundingMode.HALF_UP)).isEqualByComparingTo("3764137.03");
        // 10 runs of 1-run copies take 10 / 0.379166... attempts
        assertThat(copy.attemptsFor(10).setScale(4, RoundingMode.HALF_UP)).isEqualByComparingTo("26.3736");
        assertThat(copy.secondsPerAttempt()).isEqualTo(3_917 + 87_108);
    }

    @Test
    void aTechOneCopyFromContractsIsItsPriceAndNoCopyingJob() {
        copies.put(THORAX_BLUEPRINT, new InventionCosting.TechOneCopy.Bought(new BigDecimal("30000")));

        var copy = phobos(null);

        assertThat(copy.techOneCopy()).isEqualByComparingTo("30000");
        assertThat(copy.techOneCopyBought()).isTrue();
        assertThat(copy.copying()).isNull();
        assertThat(copy.copyingSeconds()).isZero();
    }

    @Test
    void aSourceWhoseTechOneCopyCannotBeHadGivesNothing() {
        copies.remove(THORAX_BLUEPRINT);

        assertThat(costing().cost(PHOBOS, FROM_THORAX, Optional.empty(), TERMS)).isEmpty();
        assertThat(costing().options(PHOBOS, List.of(ATTAINMENT), TERMS)).isEmpty();
    }

    @Test
    void anUnpricedDatacoreOrDecryptorLeavesTheCostUnknownAndNamesIt() {
        prices.remove(PHYSICS_DATACORE);
        prices.remove(ATTAINMENT.type());

        var copy = phobos(ATTAINMENT);

        assertThat(copy.priced()).isFalse();
        assertThat(copy.unpriced()).containsExactly(PHYSICS_DATACORE, ATTAINMENT.type());
        assertThat(copy.perAttempt()).isNull();
        assertThat(copy.perRun()).isNull();
    }

    @Test
    void theOptionsAreNoDecryptorAndEachDecryptorEachFromItsCheapestSource() {
        // a second source with a better chance and the same datacores: it is cheaper for every option
        var better = new InventionRecipe.Source(new TypeId(999), FROM_THORAX.datacores(), new BigDecimal("0.30"), 1, 128_100, 9_600);
        recipes.put(new TypeId(999), recipes.get(THORAX_BLUEPRINT));
        copies.put(new TypeId(999), new InventionCosting.TechOneCopy.Copied());
        var recipe = new InventionRecipe(PHOBOS.product(), PHOBOS_BLUEPRINT, List.of(FROM_THORAX, better));

        var options = costing().options(recipe, List.of(ATTAINMENT, AUGMENTATION), TERMS);

        assertThat(options).extracting(InventedCopy::decryptor).containsExactly(null, ATTAINMENT, AUGMENTATION);
        assertThat(options).extracting(InventedCopy::source).containsOnly(new TypeId(999));
    }

    @Test
    void anOptionWithAnUnpricedDecryptorIsStillListedInItsPlace() {
        prices.remove(AUGMENTATION.type());

        var options = costing().options(PHOBOS, List.of(AUGMENTATION, ATTAINMENT), TERMS);

        assertThat(options).extracting(InventedCopy::decryptor).containsExactly(null, AUGMENTATION, ATTAINMENT);
        assertThat(options.get(1).priced()).isFalse();
    }
}
