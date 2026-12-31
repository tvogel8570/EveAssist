package com.eveassist.industry.internal.project.progress.domain;

import com.eveassist.industry.internal.costing.domain.JobCosting;
import com.eveassist.industry.internal.costing.domain.PlanProduct;
import com.eveassist.industry.internal.project.costing.domain.ProjectCosting;
import com.eveassist.industry.internal.project.costing.domain.ProjectDefinition;
import com.eveassist.sde.Recipe;
import com.eveassist.sde.TypeId;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.function.Function;

/**
 * What is left of a project, given what is held for it. One walk, parents before parts: what is held of an item comes off
 * what is needed of it, and only what is still to be built raises the need for its parts and materials. So with a parent
 * finished, its parts are needed no more, and any that are held are surplus.
 */
public final class ProjectProgress {

    private ProjectProgress() {
    }

    /**
     * @param project the products, the bought parts and how each built item is made
     * @param held    the units of each item in the project's containers
     * @param inJobs  the units of each item that the project's running jobs will deliver
     * @return a line for every item of the project, parents before parts, also those no longer needed
     */
    public static List<ProgressLine> of(ProjectDefinition project, Map<TypeId, Long> held,
            Map<TypeId, Long> inJobs,
            Function<TypeId, Optional<Recipe>> recipes) {
        var bought = new HashSet<>(project.boughtParts());
        project.products().forEach(product -> bought.remove(product.type()));
        var demand = new HashMap<TypeId, Long>();
        for (PlanProduct product : project.products()) {
            demand.merge(product.type(), product.quantity(), Long::sum);
        }

        var lines = new ArrayList<ProgressLine>();
        for (var type : ProjectCosting.parentsFirst(project.products(), bought, recipes)) {
            long needed = demand.getOrDefault(type, 0L);
            long have = held.getOrDefault(type, 0L);
            long coming = inJobs.getOrDefault(type, 0L);
            long missing = Math.max(0, needed - have - coming);
            var recipe = recipes.apply(type);
            boolean built = recipe.isPresent() && !bought.contains(type);
            lines.add(new ProgressLine(type, built, needed, have, coming, missing, Math.max(0, have + coming - needed)));
            if (!built || missing == 0) {
                continue;
            }
            var build = project.builds().get(type);
            if (build == null) {
                throw new IllegalArgumentException("The project has no blueprint choice for item " + type.value());
            }
            // the jobs still to install, split as the project's costing splits them: materials are rounded for each job
            for (var job : build.jobsFor(recipe.get(), Math.ceilDiv(missing, recipe.get().unitsPerRun()))) {
                for (var material : recipe.get().materials()) {
                    demand.merge(material.material(),
                            JobCosting.materialQuantity(material.quantity(), job.runs(), job.terms()), Long::sum);
                }
            }
        }
        return lines;
    }
}
