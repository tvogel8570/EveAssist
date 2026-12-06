package com.eveassist.industry.internal.project.costing.domain;

import com.eveassist.sde.TypeId;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * Chooses, for each item that can be built several ways (an invented item with "cheapest" decryptor), the way that gives the
 * whole project its lowest delivered cost, <b>one item at a time</b>: each item tries its ways with the others held at their
 * current choice, in the order given, which is the order costing reaches them. About one costing per way of each item, rather
 * than one per combination (agreed with the developer on 2026-12-05).
 *
 * <p>It can stop short of the cheapest combination when items share a part made in batches, because one item's choice changes what
 * the others' are worth (documentation/architecture/invention-in-plans-and-projects.md, Costing, gives an example and the bound).
 */
public final class CheapestBuilds {

    private CheapestBuilds() {
    }

    /**
     * The index of the way kept for each item.
     *
     * @param project the project with every built item's build, those of the items to choose for among them; the build an item
     *        has there is where it starts, and is kept on a tie
     * @param ways each item to choose for and its ways, in the order to choose them; the item's build in {@code project} must be
     *        one of them
     */
    public static Map<TypeId, Integer> choose(ProjectCosting costing, ProjectDefinition project, Map<TypeId, List<ProjectBuild>> ways) {
        var builds = new HashMap<>(project.builds());
        var chosen = new LinkedHashMap<TypeId, Integer>();
        for (var entry : ways.entrySet()) {
            var type = entry.getKey();
            var options = entry.getValue();
            int start = options.indexOf(builds.get(type));
            if (start < 0) {
                throw new IllegalArgumentException("The build of " + type + " is not one of its ways");
            }
            int best = start;
            var lowest = options.size() > 1 ? costWith(costing, project, builds, type, options.get(start)) : null;
            for (int i = 0; i < options.size(); i++) {
                if (i == start) {
                    continue;
                }
                var cost = costWith(costing, project, builds, type, options.get(i));
                if (cost.compareTo(lowest) < 0) {
                    lowest = cost;
                    best = i;
                }
            }
            builds.put(type, options.get(best));
            chosen.put(type, best);
        }
        return chosen;
    }

    private static java.math.BigDecimal costWith(
            ProjectCosting costing, ProjectDefinition project, Map<TypeId, ProjectBuild> builds, TypeId type, ProjectBuild build) {
        var trial = new HashMap<>(builds);
        trial.put(type, build);
        return costing.cost(new ProjectDefinition(project.products(), project.boughtParts(), trial, project.settings())).deliveredCost();
    }
}
