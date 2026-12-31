package com.eveassist.industry.internal.project.progress.domain;

import static org.assertj.core.api.Assertions.assertThat;

import com.eveassist.industry.internal.costing.domain.BuilderTerms;
import com.eveassist.industry.internal.costing.domain.FacilityTerms;
import com.eveassist.industry.internal.costing.domain.JobTerms;
import com.eveassist.industry.internal.costing.domain.PlanProduct;
import com.eveassist.industry.internal.costing.domain.SplitPolicy;
import com.eveassist.industry.internal.project.costing.domain.ProjectBuild;
import com.eveassist.industry.internal.project.costing.domain.ProjectDefinition;
import com.eveassist.industry.internal.project.domain.ProjectSettings;
import com.eveassist.sde.Recipe;
import com.eveassist.sde.RecipeMaterial;
import com.eveassist.sde.TypeId;
import java.math.BigDecimal;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import org.junit.jupiter.api.Test;

/** What is left of a project. A ship of ten ore and two parts, each part of a hundred ore. */
class ProjectProgressTest {

    private static final TypeId SHIP = new TypeId(1);
    private static final TypeId PART = new TypeId(2);
    private static final TypeId ORE = new TypeId(3);

    private static final Map<TypeId, Recipe> RECIPES = Map.of(
            SHIP, new Recipe(SHIP, 1, 600, List.of(new RecipeMaterial(PART, 2), new RecipeMaterial(ORE, 10))),
            PART, new Recipe(PART, 1, 600, List.of(new RecipeMaterial(ORE, 100))));

    /** ME 10 in a structure with a 1% material bonus, so a job takes 0.9 times 0.99 of the base quantity. */
    private static final JobTerms TERMS = new JobTerms(10, 20, new FacilityTerms(BigDecimal.ONE, BigDecimal.ZERO,
            BigDecimal.ZERO, BigDecimal.ZERO, BigDecimal.ZERO, BigDecimal.ZERO, BigDecimal.ZERO, BigDecimal.ZERO),
            BuilderTerms.NONE);

    private static ProjectDefinition project(long ships, Set<TypeId> bought, ProjectBuild partBuild) {
        return new ProjectDefinition(List.of(new PlanProduct(SHIP, ships)), bought,
                Map.of(SHIP, ProjectBuild.oneJob(TERMS), PART, partBuild), ProjectSettings.defaults());
    }

    private static List<ProgressLine> progress(ProjectDefinition project, Map<TypeId, Long> held) {
        return ProjectProgress.of(project, held, Map.of(), type -> Optional.ofNullable(RECIPES.get(type)));
    }

    private static ProgressLine line(TypeId type, boolean built, long needed, long have, long missing, long surplus) {
        return new ProgressLine(type, built, needed, have, 0, missing, surplus);
    }

    @Test
    void whatIsInJobsIsNotToBuildAgainAndAsksForNothing() {
        // both ships are in a job: nothing is left, and the 3 parts held are surplus
        assertThat(ProjectProgress.of(project(2, Set.of(), ProjectBuild.oneJob(TERMS)), Map.of(PART, 3L), Map.of(SHIP, 3L),
                type -> Optional.ofNullable(RECIPES.get(type)))).containsExactly(
                new ProgressLine(SHIP, true, 2, 0, 3, 0, 1), new ProgressLine(PART, true, 0, 3, 0, 0, 3),
                new ProgressLine(ORE, false, 0, 0, 0, 0, 0));
    }

    @Test
    void withNothingHeldEverythingIsStillNeededAtTheBlueprintsAndStructuresBonuses() {
        // ships: 2 runs. parts: 2 x 2 x 0.891 = 3.564, so 4. ore for the ships: 10 x 2 x 0.891 = 17.82, so 18.
        // ore for the 4 parts: 100 x 4 x 0.891 = 356.4, so 357
        assertThat(progress(project(2, Set.of(), ProjectBuild.oneJob(TERMS)), Map.of())).containsExactly(
                line(SHIP, true, 2, 0, 2, 0), line(PART, true, 4, 0, 4, 0), line(ORE, false, 375, 0, 375, 0));
    }

    @Test
    void whatIsHeldComesOffAndOnlyWhatIsStillToBuildAsksForMaterials() {
        // 3 parts held, so 1 to build: 100 x 0.891 = 89.1, so 90 ore, with the ships' 18
        assertThat(progress(project(2, Set.of(), ProjectBuild.oneJob(TERMS)), Map.of(PART, 3L, ORE, 100L))).containsExactly(
                line(SHIP, true, 2, 0, 2, 0), line(PART, true, 4, 3, 1, 0), line(ORE, false, 108, 100, 8, 0));
    }

    @Test
    void withTheProductsFinishedNothingIsNeededAndWhatIsHeldIsSurplus() {
        assertThat(progress(project(2, Set.of(), ProjectBuild.oneJob(TERMS)), Map.of(SHIP, 2L, PART, 5L))).containsExactly(
                line(SHIP, true, 2, 2, 0, 0), line(PART, true, 0, 5, 0, 5), line(ORE, false, 0, 0, 0, 0));
    }

    @Test
    void aBoughtPartIsToBuyAndItsOwnMaterialsAreNotInTheProject() {
        assertThat(progress(project(2, Set.of(PART), ProjectBuild.oneJob(TERMS)), Map.of(PART, 1L))).containsExactlyInAnyOrder(
                line(SHIP, true, 2, 0, 2, 0), line(PART, false, 4, 1, 3, 0), line(ORE, false, 18, 0, 18, 0));
    }

    @Test
    void theRunsLeftAreSplitIntoJobsAsTheProjectSplitsThemAndEachJobIsRounded() {
        // one part to a job, as from invented copies of one run: 4 jobs of 90 ore each are 360, where one job takes 357
        var oneRunEach = new ProjectBuild.Typed(TERMS, BigDecimal.ZERO, SplitPolicy.LEAST_COST, 1L);

        assertThat(progress(project(2, Set.of(), oneRunEach), Map.of())).contains(line(ORE, false, 378, 0, 378, 0));
    }
}
