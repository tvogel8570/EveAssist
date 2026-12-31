package com.eveassist.industry.internal.project.progress.domain;

import com.eveassist.industry.internal.project.costing.domain.ProjectDefinition;
import com.eveassist.sde.Recipe;
import com.eveassist.sde.TypeId;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.function.Function;

/** Whether the blueprints held have the runs for what is left to build. Runs only: no time is worked out. */
public final class BlueprintCoverage {

    private BlueprintCoverage() {
    }

    /**
     * @param lines the project's progress
     * @param held  the blueprints that count, by the item they make
     * @return a line for each item with something left to build, in the order of the progress
     */
    public static List<BlueprintLine> of(ProjectDefinition project, List<ProgressLine> lines,
            Map<TypeId, List<HeldBlueprint>> held, Function<TypeId, Optional<Recipe>> recipes) {
        return lines.stream().filter(line -> line.built() && line.missing() > 0).map(line -> {
            var recipe = recipes.apply(line.type()).orElseThrow();
            long needed = Math.ceilDiv(line.missing(), recipe.unitsPerRun());
            var blueprints = held.getOrDefault(line.type(), List.of());
            boolean original = blueprints.stream().anyMatch(HeldBlueprint::original);
            long runs = blueprints.stream().filter(blueprint -> !blueprint.original()).mapToLong(HeldBlueprint::runs).sum();
            var me = project.builds().get(line.type()).jobsFor(recipe, needed).getFirst().terms().me();
            return new BlueprintLine(line.type(), needed, runs, original, original ? 0 : Math.max(0, needed - runs), me,
                    blueprints);
        }).toList();
    }
}
