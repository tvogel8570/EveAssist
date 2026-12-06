package com.eveassist.industry.internal.costing.domain;

import static org.assertj.core.api.Assertions.assertThat;

import com.eveassist.sde.Decryptor;
import com.eveassist.sde.InventionRecipe;
import com.eveassist.sde.Recipe;
import com.eveassist.sde.RecipeMaterial;
import com.eveassist.sde.TypeId;
import java.math.BigDecimal;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.function.Function;
import org.junit.jupiter.api.Test;

/**
 * Which invented copies a type can be built from, and what the research facility lacks for them. The amounts are
 * {@link InventionCostingTest}'s to check; here they only need a price or none. The rules were the analysis's own until
 * 2026-12-05, when they moved here for projects to share, and none of the analysis's tests covered a copying gap or an
 * unpriced decryptor for a part.
 */
class InventedBuildsTest {

    private static final TypeId TECH_TWO = new TypeId(100);
    private static final TypeId TECH_TWO_BLUEPRINT = new TypeId(101);
    private static final TypeId TECH_ONE = new TypeId(200);
    private static final TypeId TECH_ONE_BLUEPRINT = new TypeId(201);
    private static final TypeId DATACORE = new TypeId(300);
    private static final TypeId MATERIAL = new TypeId(500);
    private static final Decryptor DECRYPTOR = new Decryptor(new TypeId(400), BigDecimal.ONE, 1, 1, 2);

    private static final InventionRecipe RECIPE = new InventionRecipe(TECH_TWO, TECH_TWO_BLUEPRINT, List.of(
            new InventionRecipe.Source(TECH_ONE_BLUEPRINT, List.of(new RecipeMaterial(DATACORE, 1)), new BigDecimal("0.5"), 10,
                    1_000, 100)));
    private static final Map<TypeId, Recipe> BLUEPRINTS = Map.of(
            TECH_TWO_BLUEPRINT, new Recipe(TECH_TWO, 1, 0, List.of(new RecipeMaterial(MATERIAL, 1))),
            TECH_ONE_BLUEPRINT, new Recipe(TECH_ONE, 1, 0, List.of(new RecipeMaterial(MATERIAL, 1))));
    private static final FacilityAnswer FREE = new FacilityAnswer.Terms(FacilityTerms.NONE);

    private final Map<TypeId, BigDecimal> prices = new HashMap<>(Map.of(DATACORE, BigDecimal.TEN, DECRYPTOR.type(), BigDecimal.ONE));
    private InventionCosting.TechOneCopy techOneCopy = new InventionCosting.TechOneCopy.Copied();

    private InventedBuilds builds(ResearchAnswers research) {
        var costing = new InventionCosting(type -> Optional.ofNullable(BLUEPRINTS.get(type)), type -> Optional.ofNullable(prices.get(type)),
                type -> Optional.of(BigDecimal.ZERO), type -> type.equals(TECH_ONE_BLUEPRINT) ? Optional.of(techOneCopy) : Optional.empty());
        return new InventedBuilds(type -> type.equals(TECH_TWO) ? Optional.of(RECIPE) : Optional.empty(), List.of(DECRYPTOR),
                type -> Optional.ofNullable(BLUEPRINTS.get(type)), costing, research, InventionCosting.Skills.ALL_FIVE);
    }

    /** Answers copying and invention apart, and only for the type each is asked by: the Tech I and the Tech II product. */
    private static ResearchAnswers research(FacilityAnswer copying, FacilityAnswer invention) {
        Function<TypeId, FacilityAnswer> copies = type -> {
            assertThat(type).as("copying is asked by the Tech I product").isEqualTo(TECH_ONE);
            return copying;
        };
        Function<TypeId, FacilityAnswer> invents = type -> {
            assertThat(type).as("invention is asked by the Tech II product").isEqualTo(TECH_TWO);
            return invention;
        };
        return new ResearchAnswers(copies, invents);
    }

    @Test
    void everyPricedOptionCanBeUsedWhereTheFacilityCopiesAndInvents() {
        var made = builds(research(FREE, FREE)).of(TECH_TWO);

        assertThat(made.inventionGap()).isNull();
        assertThat(made.copyingGap()).isNull();
        assertThat(made.options()).extracting(InventedCopy::decryptor).containsExactly(null, DECRYPTOR);
        assertThat(made.usable()).isEqualTo(made.options());
    }

    @Test
    void anOptionWithNoPriceIsKeptToNameWhatLacksOneButCannotBeUsed() {
        prices.remove(DECRYPTOR.type());

        var made = builds(research(FREE, FREE)).of(TECH_TWO);

        assertThat(made.options()).hasSize(2);
        assertThat(made.usable()).extracting(InventedCopy::decryptor).containsExactly((Decryptor) null);
    }

    @Test
    void aTechOneCopyThatCannotBeMadeThereLeavesNothingToUse() {
        var made = builds(research(new FacilityAnswer.NotOffered(), FREE)).of(TECH_TWO);

        assertThat(made.copyingGap()).isEqualTo(InventedBuilds.Gap.NOT_OFFERED);
        assertThat(made.inventionGap()).isNull();
        assertThat(made.usable()).isEmpty();
    }

    @Test
    void aTechOneCopyBoughtFromContractsNeedsNoCopying() {
        techOneCopy = new InventionCosting.TechOneCopy.Bought(new BigDecimal("1000"));

        var made = builds(research(new FacilityAnswer.MissingIndex(), FREE)).of(TECH_TWO);

        assertThat(made.copyingGap()).isEqualTo(InventedBuilds.Gap.MISSING_INDEX);
        assertThat(made.usable()).hasSize(2).allMatch(InventedCopy::techOneCopyBought);
    }

    @Test
    void whatCannotBeInventedThereHasNothingToUseAndSaysWhy() {
        var noIndex = builds(research(FREE, new FacilityAnswer.MissingIndex())).of(TECH_TWO);
        var notOffered = builds(research(FREE, new FacilityAnswer.NotOffered())).of(TECH_TWO);

        assertThat(noIndex.inventionGap()).isEqualTo(InventedBuilds.Gap.MISSING_INDEX);
        assertThat(notOffered.inventionGap()).isEqualTo(InventedBuilds.Gap.NOT_OFFERED);
        assertThat(noIndex.usable()).isEmpty();
        assertThat(notOffered.usable()).isEmpty();
    }

    @Test
    void withNoResearchFacilityTheJobsAreFreeAndNothingIsAGap() {
        var made = builds(null).of(TECH_TWO);

        assertThat(made.inventionGap()).isNull();
        assertThat(made.copyingGap()).isNull();
        assertThat(made.usable()).hasSize(2);
    }

    @Test
    void aTypeIsWorkedOutOnce() {
        var builds = builds(research(FREE, FREE));

        assertThat(builds.of(TECH_TWO)).isSameAs(builds.of(TECH_TWO));
    }

    @Test
    void aWayTakesTheCopysEfficiencyAndCostAndTheManufacturingJobsFacilityAndBuilder() {
        var copy = builds(research(FREE, FREE)).of(TECH_TWO).options().get(1);
        var facility = new FacilityTerms(BigDecimal.ONE, BigDecimal.ZERO, BigDecimal.ZERO, BigDecimal.ZERO, BigDecimal.ZERO,
                BigDecimal.ZERO, BigDecimal.ZERO, BigDecimal.ZERO);
        var manufacturing = new JobTerms(10, 20, facility, BuilderTerms.NONE);

        var way = InventedBuilds.way(copy, manufacturing);

        assertThat(way.terms()).isEqualTo(new JobTerms(3, 6, facility, BuilderTerms.NONE));
        assertThat(way.blueprintCostPerRun()).isEqualByComparingTo(copy.perRun());
        assertThat(way.largestJob()).isEqualTo(11L);
    }
}
