package com.eveassist.industry.internal.project.costing.application;

import com.eveassist.identity.Viewer;
import com.eveassist.industry.ProjectId;
import com.eveassist.industry.internal.costing.domain.PlanPrice;
import com.eveassist.industry.internal.project.application.ProjectChangedException;
import com.eveassist.industry.internal.project.application.ProjectEntry;
import com.eveassist.industry.internal.project.application.ProjectNotFoundException;
import com.eveassist.industry.internal.project.application.ProjectRecipes;
import com.eveassist.industry.internal.project.application.ProjectRepository;
import com.eveassist.industry.internal.project.costing.domain.ProjectCost;
import com.eveassist.industry.internal.project.costing.domain.ProjectCosting;
import com.eveassist.industry.internal.project.costing.domain.ProjectDefinition;
import com.eveassist.industry.internal.project.domain.Project;
import com.eveassist.industry.internal.project.domain.ProjectLockedException;
import com.eveassist.market.AdjustedPriceService;
import com.eveassist.sde.TypeId;
import java.math.BigDecimal;
import java.time.Clock;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import org.jmolecules.architecture.hexagonal.PrimaryPort;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Costs a Draft on request: it reads the project, the facilities it uses, the SDE and the adjusted prices, hands them to
 * {@link ProjectCosting} and gives the result back. It writes nothing, and costing happens only when asked for (decided on
 * 2026-11-18), never as the side effect of an edit or of opening a project.
 *
 * <p>A project costs with its own prices, at its own price side, and never with anything fresher. The adjusted prices, which the install
 * cost depends on, are CCP's and shared: they are the ones stored when this is called, and {@link ProjectEntry} refreshes them first
 * when it is asked to cost. The result says how old they are. An item with no facility chosen is
 * costed with none, and the result says so, because its install cost is then missing and no quote may be issued from it.
 */
@Service
@PrimaryPort
@Transactional(readOnly = true)
public class ProjectCostings {

    private static final org.slf4j.Logger log = org.slf4j.LoggerFactory.getLogger(ProjectCostings.class);

    private final ProjectRepository projects;
    private final ProjectRecipes recipes;
    private final ProjectBuilds builds;
    private final AdjustedPriceService adjustedPrices;
    private final ProjectCostingRepository costings;
    private final Clock clock;
    private final String appCommit;

    ProjectCostings(ProjectRepository projects, ProjectRecipes recipes, ProjectBuilds builds,
            AdjustedPriceService adjustedPrices, ProjectCostingRepository costings, Clock clock,
            @Value("${eveassist.build.commit:dev}") String appCommit) {
        this.projects = projects;
        this.recipes = recipes;
        this.builds = builds;
        this.adjustedPrices = adjustedPrices;
        this.costings = costings;
        this.clock = clock;
        this.appCommit = appCommit;
    }

    /**
     * What the invented copies a costing used were bought with, whose prices the trace keeps: the datacores of each copy's source,
     * its decryptor, and its Tech I copy when that is bought from contracts. A project folds them into the blueprint cost, so they
     * are not among the items it buys.
     */
    private java.util.Set<TypeId> inventionInputs(ProjectCostResult result) {
        var types = new java.util.HashSet<TypeId>();
        result.invented().forEach((type, copy) -> {
            recipes.inventionOf(type).ifPresent(recipe -> recipe.sources().stream()
                    .filter(source -> source.blueprint().equals(copy.source()))
                    .forEach(source -> source.datacores().forEach(datacore -> types.add(datacore.material()))));
            if (copy.decryptor() != null) {
                types.add(copy.decryptor().type());
            }
            if (copy.techOneCopyBought()) {
                types.add(copy.source());
            }
        });
        return types;
    }

    /** Costs the Draft and gives the result back, writing nothing. */
    public ProjectCostResult cost(Viewer viewer, ProjectId id) {
        return compute(viewer, id).result();
    }

    /**
     * Costs the Draft and stores the costing and its trace as the Draft's latest, replacing the ones before. A costing for an earlier
     * edit than the one stored is refused ({@link ProjectChangedException}), so a slow costing cannot overwrite a newer one.
     */
    @Transactional
    public ProjectCostResult costAndStore(Viewer viewer, ProjectId id) {
        var started = System.nanoTime();
        var computed = compute(viewer, id);
        var result = computed.result();
        // how long a costing takes, which choosing each invented item's decryptor multiplies (one costing per decryptor option)
        log.info("Costed project {} in {} ms: {} jobs, {} items built from invented copies", id.value(),
                (System.nanoTime() - started) / 1_000_000, result.cost().jobs().size(), result.invented().size());
        var costedAt = clock.instant();
        var mode = computed.project().config().settings().mode();
        var stored = new StoredCosting(result.costedProjectVersion(), result.sdeVersion(), result.pricesAsOf(), costedAt,
                result.cost().deliveredCost(), result.quotable(), CostingDocuments.costing(result, mode, costedAt));
        var trace = CostingDocuments.trace(result, computed.project(), computed.adjusted(), appCommit, costedAt, inventionInputs(result));
        switch (costings.saveDraft(viewer, id, stored, trace)) {
            case SAVED -> { }
            case STALE -> throw new ProjectChangedException();
            case LOCKED -> throw new ProjectLockedException();
            case NOT_FOUND -> throw new ProjectNotFoundException();
        }
        return result;
    }

    /** The Draft's latest stored costing, if it has one. Whether it is out of date is for the caller to say from its version. */
    public Optional<StoredCosting> latest(Viewer viewer, ProjectId id) {
        return costings.findDraft(viewer, id);
    }

    /** The trace of the Draft's latest stored costing. */
    public Optional<TraceDocumentV1> latestTrace(Viewer viewer, ProjectId id) {
        return costings.findDraftTrace(viewer, id);
    }

    private record Computed(Project project, Map<TypeId, BigDecimal> adjusted, ProjectCostResult result) {
    }

    private Computed compute(Viewer viewer, ProjectId id) {
        var project = projects.find(viewer, id).orElseThrow(ProjectNotFoundException::new);
        if (!project.draft()) {
            throw new ProjectLockedException();
        }
        if (project.products().isEmpty()) {
            throw new NothingToCostException();
        }
        var chosen = builds.of(viewer, project);
        var prices = project.prices();
        var costing = new ProjectCosting(recipes::recipeFor, chosen.unitPrices(), type -> Optional.ofNullable(chosen.adjusted().get(type)),
                recipes::unitVolume);
        var config = project.config();
        var comparison = costing.compareToLeastCost(
                new ProjectDefinition(project.products(), project.boughtParts(), chosen.builds(), config.settings()));
        var warnings = new ArrayList<>(comparison.chosen().warnings());
        warnings.addAll(chosen.warnings());
        return new Computed(project, chosen.adjusted(), new ProjectCostResult(id, project.version(), recipes.sdeVersion(),
                oldestBoughtPrice(comparison.chosen(), prices), adjustedPrices.age().orElse(null), comparison, warnings, chosen.invented()));
    }

    /** The oldest price among the items that are bought, which is when the costing's prices were last taken. */
    private static Instant oldestBoughtPrice(ProjectCost cost, Map<TypeId, PlanPrice> prices) {
        return cost.bought().stream().map(item -> prices.get(item.type())).filter(Objects::nonNull)
                .map(PlanPrice::asOf).min(Instant::compareTo).orElse(null);
    }
}
