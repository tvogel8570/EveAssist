package com.eveassist.industry.internal.project.progress.application;

import com.eveassist.identity.Viewer;
import com.eveassist.industry.ProjectId;
import com.eveassist.industry.internal.costing.domain.InventedCopy;
import com.eveassist.industry.internal.project.application.ProjectNotFoundException;
import com.eveassist.industry.internal.project.application.ProjectRecipes;
import com.eveassist.industry.internal.project.application.ProjectRepository;
import com.eveassist.industry.internal.project.costing.application.OwnedBlueprintsNotAvailableException;
import com.eveassist.industry.internal.project.costing.application.ProjectBuilds;
import com.eveassist.industry.internal.project.costing.domain.ProjectDefinition;
import com.eveassist.industry.internal.project.domain.Project;
import com.eveassist.industry.internal.project.progress.domain.HeldBlueprint;
import com.eveassist.industry.internal.project.progress.domain.BlueprintCoverage;
import com.eveassist.industry.internal.project.progress.domain.JobMatching;
import com.eveassist.industry.internal.project.progress.domain.ProgressLine;
import com.eveassist.industry.internal.project.progress.domain.ProjectProgress;
import com.eveassist.industry.internal.project.progress.domain.StoredJob;
import com.eveassist.inventory.CorporationStock;
import com.eveassist.inventory.StockBlueprint;
import com.eveassist.inventory.StockContainer;
import com.eveassist.inventory.StockItem;
import com.eveassist.sde.Recipe;
import com.eveassist.sde.TypeId;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.stream.Collectors;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * What is left to build and to buy, worked out when asked from the stored assets and stored nowhere. It reads nothing from
 * ESI: a page queues that with {@code ProjectEntry.refreshProgress}.
 */
@Service
@Transactional(readOnly = true)
public class ProjectProgressQueries {

    private static final Set<String> RUNNING = Set.of("active", "paused", "ready");

    private final ProjectRepository projects;
    private final ProjectRecipes recipes;
    private final ProjectBuilds builds;
    private final ProjectContainers containers;
    private final ProjectContainerRepository links;
    private final CorporationStock stock;
    private final ProjectJobRepository jobs;
    private final ProjectJobs projectJobs;
    private final JobFetcher jobFetcher;

    ProjectProgressQueries(ProjectRepository projects, ProjectRecipes recipes, ProjectBuilds builds,
            ProjectContainers containers, ProjectContainerRepository links, CorporationStock stock,
            ProjectJobRepository jobs, ProjectJobs projectJobs, JobFetcher jobFetcher) {
        this.jobs = jobs;
        this.projectJobs = projectJobs;
        this.jobFetcher = jobFetcher;
        this.projects = projects;
        this.recipes = recipes;
        this.builds = builds;
        this.containers = containers;
        this.links = links;
        this.stock = stock;
    }

    /** A project in either state, with the facilities as they are now, because jobs are installed now. */
    public ProgressView of(Viewer viewer, ProjectId id) {
        var project = projects.find(viewer, id).orElseThrow(ProjectNotFoundException::new);
        var linked = containers.linked(viewer, id);
        // only a live link counts: an archived project's containers may be another project's by now
        var counted = links.of(viewer, id).stream().filter(ProjectContainerRepository.Link::live)
                .map(ProjectContainerRepository.Link::itemId).collect(Collectors.toSet());
        var asOf = linked.stream().map(LinkedContainer::found).filter(Objects::nonNull).map(StockContainer::dataAt)
                .filter(Objects::nonNull).min(Instant::compareTo).orElse(null);
        List<ProgressLine> lines = List.of();
        var invented = Set.<TypeId>of();
        var warnings = List.<com.eveassist.industry.internal.project.costing.domain.ProjectWarning>of();
        var ownedBlueprints = false;
        var blueprints = List.<BlueprintRow>of();
        if (!project.products().isEmpty()) {
            try {
                var chosen = builds.of(viewer, project);
                var definition = new ProjectDefinition(project.products(), project.boughtParts(), chosen.builds(),
                        project.config().settings());
                lines = ProjectProgress.of(definition, held(viewer, counted), inJobs(viewer, id), recipes::recipeFor);
                invented = chosen.invented().keySet();
                warnings = chosen.warnings();
                if (stock.blueprintsEnabled(viewer)) {
                    blueprints = blueprints(viewer, definition, lines, chosen.invented(), counted);
                }
            } catch (OwnedBlueprintsNotAvailableException owned) {
                ownedBlueprints = true;
            }
        }
        var rows = rows(viewer, lines, invented, counted);
        return new ProgressView(project.name(), stock.reading(viewer) || jobFetcher.running(viewer), rows.stream().filter(row -> row.line().built()).toList(),
                rows.stream().filter(row -> !row.line().built()).toList(), linked, stock.sources(viewer),
                stock.enabled(viewer), asOf, project.archived(), ownedBlueprints, warnings,
                stock.blueprintsEnabled(viewer), blueprints, stock.blueprintProblems(viewer),
                jobFetcher.enabled(viewer), jobs.oldestData(viewer),
                jobFetcher.enabled(viewer) ? projectJobs.unassigned(viewer) : List.of(),
                jobFetcher.enabled(viewer) ? projectJobs.of(viewer, id) : List.of());
    }

    private List<BlueprintRow> blueprints(Viewer viewer, ProjectDefinition definition, List<ProgressLine> lines,
            Map<TypeId, InventedCopy> inventions, Set<Long> counted) {
        // what each held blueprint makes; the ones that make nothing here are left out
        var byItem = new HashMap<TypeId, List<StockBlueprint>>();
        for (var blueprint : stock.blueprints(viewer)) {
            recipes.recipeOfBlueprint(blueprint.type()).ifPresent(
                    recipe -> byItem.computeIfAbsent(recipe.product(), product -> new ArrayList<>()).add(blueprint));
        }
        var held = new HashMap<TypeId, List<HeldBlueprint>>();
        byItem.forEach((item, all) -> held.put(item, all.stream().filter(b -> counted.contains(b.locationId()))
                .map(ProjectProgressQueries::heldAs).toList()));
        var holders = links.held(viewer);
        return BlueprintCoverage.of(definition, lines, held, inventions, recipes::recipeFor, recipes::recipeOfBlueprint).stream().map(line -> {
            var alike = line.held().stream().collect(Collectors.groupingBy(b -> b, LinkedHashMap::new, Collectors.counting()))
                    .entrySet().stream().map(e -> new BlueprintRow.Same(e.getKey(), e.getValue())).toList();
            List<BlueprintRow.Elsewhere> elsewhere = line.runsShort() == 0 ? List.of()
                    : byItem.getOrDefault(line.type(), List.of()).stream().filter(b -> !counted.contains(b.locationId()))
                            .map(b -> {
                                var other = holders.get(b.locationId());
                                return new BlueprintRow.Elsewhere(heldAs(b), b.holderName(), b.placeName(),
                                        b.containerName(), b.divisionName(), other == null ? null : other.name(), 1);
                            })
                            .collect(Collectors.groupingBy(e -> e, LinkedHashMap::new, Collectors.counting()))
                            .entrySet().stream().map(e -> {
                                var k = e.getKey();
                                return new BlueprintRow.Elsewhere(k.blueprint(), k.holderName(), k.placeName(),
                                        k.containerName(), k.divisionName(), k.usedBy(), e.getValue());
                            })
                            .sorted(Comparator.comparing((BlueprintRow.Elsewhere e) -> e.usedBy() != null))
                            .toList();
            return new BlueprintRow(line, recipes.name(line.type()), inventions.containsKey(line.type()), alike, elsewhere);
        }).toList();
    }

    private static HeldBlueprint heldAs(StockBlueprint blueprint) {
        return new HeldBlueprint(blueprint.original(), blueprint.runs(), blueprint.me(), blueprint.te());
    }

    /** The units each item's running manufacturing jobs of this project will deliver. Delivered jobs are in the stock. */
    private Map<TypeId, Long> inJobs(Viewer viewer, ProjectId id) {
        if (!jobFetcher.enabled(viewer)) {
            return Map.of();
        }
        return jobs.all(viewer).stream()
                .filter(job -> id.equals(job.project()) && job.activityId() == JobMatching.MANUFACTURING
                        && RUNNING.contains(job.status()))
                .collect(Collectors.toMap(StoredJob::product, job -> job.runs()
                        * (long) recipes.recipeFor(job.product()).map(Recipe::unitsPerRun).orElse(1), Long::sum));
    }

    /** The units of each item in all of these containers together. */
    private Map<TypeId, Long> held(Viewer viewer, Set<Long> containerItemIds) {
        return stock.contents(viewer, containerItemIds).stream()
                .collect(Collectors.toMap(StockItem::type, StockItem::quantity, Long::sum));
    }

    private List<ProgressRow> rows(Viewer viewer, List<ProgressLine> lines, Set<TypeId> invented, Set<Long> counted) {
        var missing = lines.stream().filter(line -> line.missing() > 0).map(ProgressLine::type).toList();
        var holders = links.held(viewer);
        var elsewhere = stock.holdings(viewer, missing).stream()
                // what is in the project's own containers is already counted
                .filter(holding -> holding.containerItemId() == null || !counted.contains(holding.containerItemId()))
                .map(holding -> {
                    var other = holding.containerItemId() == null ? null : holders.get(holding.containerItemId());
                    return new GatherPlace(holding, other == null ? null : other.name());
                })
                // what another project holds comes last
                .sorted(Comparator.comparing((GatherPlace place) -> place.usedBy() != null))
                .collect(Collectors.groupingBy(place -> place.holding().type()));
        var rows = new ArrayList<ProgressRow>();
        for (var line : lines) {
            rows.add(new ProgressRow(line, recipes.name(line.type()), invented.contains(line.type()),
                    elsewhere.getOrDefault(line.type(), List.of())));
        }
        return rows;
    }
}
