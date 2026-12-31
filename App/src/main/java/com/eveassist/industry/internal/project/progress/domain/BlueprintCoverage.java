package com.eveassist.industry.internal.project.progress.domain;

import com.eveassist.industry.internal.costing.domain.InventedCopy;
import com.eveassist.industry.internal.project.costing.domain.ProjectDefinition;
import com.eveassist.sde.Recipe;
import com.eveassist.sde.TypeId;
import java.math.RoundingMode;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.function.Function;

/**
 * Whether the blueprints held have the runs for what is left to build, and for the invention that is left. Runs only: no
 * time is worked out.
 */
public final class BlueprintCoverage {

    private BlueprintCoverage() {
    }

    /**
     * @param lines      the project's progress
     * @param held       the blueprints that count, by the item they make
     * @param inventions the invented copy each invented item is built from
     * @return a line for each item with something left to build or to be invented from, in the order of the progress
     */
    public static List<BlueprintLine> of(ProjectDefinition project, List<ProgressLine> lines,
            Map<TypeId, List<HeldBlueprint>> held, Map<TypeId, InventedCopy> inventions,
            Function<TypeId, Optional<Recipe>> recipes, Function<TypeId, Optional<Recipe>> recipesOfBlueprints) {
        var toBuild = new LinkedHashMap<TypeId, Long>();
        for (var line : lines) {
            if (line.built() && line.missing() > 0) {
                toBuild.put(line.type(), Math.ceilDiv(line.missing(), recipes.apply(line.type()).orElseThrow().unitsPerRun()));
            }
        }
        // invented items first: what they lack says how many attempts their source blueprints must give
        var attempts = new HashMap<TypeId, Long>();
        var toInventFrom = new HashMap<TypeId, Long>();
        inventions.forEach((item, copy) -> {
            long shortOf = shortOf(toBuild.getOrDefault(item, 0L), held.getOrDefault(item, List.of()));
            // a source with no recipe is not a blueprint, such as the relic a Tech III item comes from
            recipesOfBlueprints.apply(copy.source()).ifPresent(source -> {
                if (shortOf > 0) {
                    long tries = copy.attemptsFor(shortOf).setScale(0, RoundingMode.CEILING).longValueExact();
                    attempts.put(item, tries);
                    toInventFrom.merge(source.product(), tries, Long::sum);
                }
            });
        });

        var items = new LinkedHashSet<TypeId>();
        lines.stream().map(ProgressLine::type)
                .filter(type -> toBuild.containsKey(type) || toInventFrom.containsKey(type)).forEach(items::add);
        items.addAll(toInventFrom.keySet());
        return items.stream().map(type -> {
            long building = toBuild.getOrDefault(type, 0L);
            long inventing = toInventFrom.getOrDefault(type, 0L);
            var blueprints = held.getOrDefault(type, List.of());
            boolean original = blueprints.stream().anyMatch(HeldBlueprint::original);
            Integer me = building == 0 ? null
                    : project.builds().get(type).jobsFor(recipes.apply(type).orElseThrow(), building).getFirst().terms().me();
            return new BlueprintLine(type, building, inventing, building + inventing, runsOnCopies(blueprints), original,
                    shortOf(building + inventing, blueprints), attempts.getOrDefault(type, 0L), me, blueprints);
        }).toList();
    }

    private static long runsOnCopies(List<HeldBlueprint> blueprints) {
        return blueprints.stream().filter(blueprint -> !blueprint.original()).mapToLong(HeldBlueprint::runs).sum();
    }

    private static long shortOf(long needed, List<HeldBlueprint> blueprints) {
        return blueprints.stream().anyMatch(HeldBlueprint::original) ? 0 : Math.max(0, needed - runsOnCopies(blueprints));
    }
}
