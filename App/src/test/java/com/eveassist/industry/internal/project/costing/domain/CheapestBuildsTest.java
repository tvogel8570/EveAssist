package com.eveassist.industry.internal.project.costing.domain;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.eveassist.industry.internal.costing.domain.BuilderTerms;
import com.eveassist.industry.internal.costing.domain.FacilityTerms;
import com.eveassist.industry.internal.costing.domain.JobTerms;
import com.eveassist.industry.internal.costing.domain.PlanProduct;
import com.eveassist.industry.internal.project.domain.ProjectSettings;
import com.eveassist.industry.internal.project.domain.ProjectSettings.QuoteMode;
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

/**
 * Choosing each item's way one at a time, on a recipe worked by hand. SHIP_A and SHIP_B each need 55 PART a run, 50 at ME 10.
 * PART is made 100 a run from 20 ORE at 100 ISK, so a run costs 2,000, and its surplus is credited at 10 ISK a unit. Each ship
 * can be built at ME 0 for nothing, or at ME 10 for a blueprint cost a run (the decryptor's way):
 *
 * <ul>
 * <li>both at ME 0: 110 PART, 2 runs, 90 surplus: 4,000 - 900 = 3,100;</li>
 * <li>one at ME 10: 105 PART, 2 runs, 95 surplus: 4,000 - 950 + the cost = 3,050 + the cost;</li>
 * <li>both at ME 10: 100 PART, 1 run, no surplus: 2,000 + twice the cost.</li>
 * </ul>
 */
class CheapestBuildsTest {

    private static final TypeId SHIP_A = new TypeId(1001);
    private static final TypeId SHIP_B = new TypeId(1002);
    private static final TypeId PART = new TypeId(1003);
    private static final TypeId ORE = new TypeId(1004);
    private static final BuilderTerms BUILDER = new BuilderTerms(5, 5, BigDecimal.ZERO);

    private final ProjectCosting costing = new ProjectCosting(
            type -> Optional.ofNullable(Map.of(
                    SHIP_A, new Recipe(SHIP_A, 1, 1000, List.of(new RecipeMaterial(PART, 55))),
                    SHIP_B, new Recipe(SHIP_B, 1, 1000, List.of(new RecipeMaterial(PART, 55))),
                    PART, new Recipe(PART, 100, 600, List.of(new RecipeMaterial(ORE, 20)))).get(type)),
            type -> Optional.ofNullable(Map.of(ORE, new BigDecimal("100"), PART, new BigDecimal("10")).get(type)),
            type -> Optional.empty(), type -> Optional.empty());

    private static ProjectBuild atMe(int me, String costPerRun) {
        return new ProjectBuild.Typed(new JobTerms(me, 0, FacilityTerms.NONE, BUILDER), new BigDecimal(costPerRun));
    }

    private static final ProjectBuild PLAIN = atMe(0, "0");

    private static ProjectDefinition project(ProjectBuild a, ProjectBuild b) {
        Map<TypeId, ProjectBuild> builds = new HashMap<>(Map.of(SHIP_A, a, SHIP_B, b, PART, atMe(0, "0")));
        return new ProjectDefinition(List.of(new PlanProduct(SHIP_A, 1), new PlanProduct(SHIP_B, 1)), Set.of(), builds,
                new ProjectSettings(BigDecimal.ZERO, BigDecimal.ZERO, BigDecimal.ZERO, QuoteMode.MARGIN, new BigDecimal("20"),
                        BigDecimal.ZERO, BigDecimal.ZERO));
    }

    private BigDecimal delivered(ProjectBuild a, ProjectBuild b) {
        return costing.cost(project(a, b)).deliveredCost();
    }

    @Test
    void theHandWorkedTotalsHold() {
        var decrypted = atMe(10, "100");

        assertThat(delivered(PLAIN, PLAIN)).isEqualByComparingTo("3100");
        assertThat(delivered(decrypted, PLAIN)).isEqualByComparingTo("3150");
        assertThat(delivered(PLAIN, decrypted)).isEqualByComparingTo("3150");
        assertThat(delivered(decrypted, decrypted)).isEqualByComparingTo("2200");
    }

    @Test
    void anItemSwitchesWhenThatAloneLowersTheTotalAndTheNextChoosesWithItsChoiceHeld() {
        // at 40 a run: one switched is 3,090, below 3,100, and then the other's switch gives 2,080
        var decrypted = atMe(10, "40");
        var ways = new java.util.LinkedHashMap<TypeId, List<ProjectBuild>>();
        ways.put(SHIP_A, List.of(PLAIN, decrypted));
        ways.put(SHIP_B, List.of(PLAIN, decrypted));

        var chosen = CheapestBuilds.choose(costing, project(PLAIN, PLAIN), ways);

        assertThat(chosen).containsEntry(SHIP_A, 1).containsEntry(SHIP_B, 1);
        assertThat(delivered(decrypted, decrypted)).isEqualByComparingTo("2080");
    }

    /** The miss the design doc names: neither switch pays alone, at 3,150, so both stay at 3,100 though both together are 2,200. */
    @Test
    void itStopsShortWhenOnlyBothSwitchingTogetherPays() {
        var decrypted = atMe(10, "100");
        var ways = new java.util.LinkedHashMap<TypeId, List<ProjectBuild>>();
        ways.put(SHIP_A, List.of(PLAIN, decrypted));
        ways.put(SHIP_B, List.of(PLAIN, decrypted));

        var chosen = CheapestBuilds.choose(costing, project(PLAIN, PLAIN), ways);

        assertThat(chosen).containsEntry(SHIP_A, 0).containsEntry(SHIP_B, 0);
    }

    @Test
    void aWayThatCostsTheSameDoesNotReplaceTheOneItStartsAt() {
        // ME 10 at 50 a run: one switched is 3,100, the same as none
        var decrypted = atMe(10, "50");
        var ways = new java.util.LinkedHashMap<TypeId, List<ProjectBuild>>();
        ways.put(SHIP_A, List.of(decrypted, PLAIN));

        assertThat(delivered(decrypted, PLAIN)).isEqualByComparingTo("3100");
        assertThat(CheapestBuilds.choose(costing, project(decrypted, PLAIN), ways)).containsEntry(SHIP_A, 0);
        ways.put(SHIP_A, List.of(PLAIN, decrypted));
        assertThat(CheapestBuilds.choose(costing, project(PLAIN, PLAIN), ways)).containsEntry(SHIP_A, 0);
    }

    @Test
    void anItemsBuildMustBeOneOfItsWays() {
        var ways = Map.<TypeId, List<ProjectBuild>>of(SHIP_A, List.of(atMe(10, "1"), atMe(5, "1")));

        assertThatThrownBy(() -> CheapestBuilds.choose(costing, project(PLAIN, PLAIN), ways))
                .isInstanceOf(IllegalArgumentException.class);
    }
}
