package com.eveassist.industry.internal.project.costing.application;

import com.eveassist.identity.Viewer;
import com.eveassist.industry.FacilityId;
import com.eveassist.industry.ProjectId;
import com.eveassist.industry.internal.costing.domain.BuilderTerms;
import com.eveassist.industry.internal.costing.domain.FacilityTerms;
import com.eveassist.industry.internal.costing.domain.JobTerms;
import com.eveassist.industry.internal.costing.domain.PlanPrice;
import com.eveassist.industry.internal.costing.domain.ProductSkill;
import com.eveassist.industry.internal.facility.application.FacilityNotFoundException;
import com.eveassist.industry.internal.facility.application.ActivityTerms;
import com.eveassist.industry.internal.facility.application.FacilityJobTerms;
import com.eveassist.sde.IndustryActivity;
import com.eveassist.industry.internal.project.application.ProjectChangedException;
import com.eveassist.industry.internal.project.application.ProjectEntry;
import com.eveassist.industry.internal.project.application.ProjectNotFoundException;
import com.eveassist.industry.internal.project.application.ProjectRecipes;
import com.eveassist.industry.internal.project.application.ProjectRepository;
import com.eveassist.industry.internal.project.costing.domain.ProjectBuild;
import com.eveassist.industry.internal.project.costing.domain.ProjectCost;
import com.eveassist.industry.internal.project.costing.domain.ProjectCosting;
import com.eveassist.industry.internal.project.costing.domain.ProjectDefinition;
import com.eveassist.industry.internal.project.costing.domain.ProjectWarning;
import com.eveassist.industry.internal.project.costing.domain.ProjectWarning.Kind;
import com.eveassist.industry.internal.project.domain.BlueprintSource;
import com.eveassist.industry.internal.project.domain.PriceSide;
import com.eveassist.industry.internal.project.domain.Project;
import com.eveassist.industry.internal.project.domain.ProjectBuilder;
import com.eveassist.industry.internal.project.domain.ProjectItem;
import com.eveassist.industry.internal.project.domain.ProjectLockedException;
import com.eveassist.market.AdjustedPriceService;
import com.eveassist.sde.TypeId;
import java.math.BigDecimal;
import java.time.Clock;
import java.time.Instant;
import java.util.ArrayList;
import java.util.HashMap;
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

    private final ProjectRepository projects;
    private final ProjectRecipes recipes;
    private final FacilityJobTerms facilities;
    private final AdjustedPriceService adjustedPrices;
    private final ProjectCostingRepository costings;
    private final Clock clock;
    private final String appCommit;

    ProjectCostings(ProjectRepository projects, ProjectRecipes recipes, FacilityJobTerms facilities,
            AdjustedPriceService adjustedPrices, ProjectCostingRepository costings, Clock clock,
            @Value("${eveassist.build.commit:dev}") String appCommit) {
        this.projects = projects;
        this.recipes = recipes;
        this.facilities = facilities;
        this.adjustedPrices = adjustedPrices;
        this.costings = costings;
        this.clock = clock;
        this.appCommit = appCommit;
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
        var computed = compute(viewer, id);
        var result = computed.result();
        var costedAt = clock.instant();
        var mode = computed.project().config().settings().mode();
        var stored = new StoredCosting(result.costedProjectVersion(), result.sdeVersion(), result.pricesAsOf(), costedAt,
                result.cost().deliveredCost(), result.quotable(), CostingDocuments.costing(result, mode, costedAt));
        var trace = CostingDocuments.trace(result, computed.project(), computed.adjusted(), appCommit, costedAt);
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
        var config = project.config();
        Map<TypeId, ProjectBuild> builds = new HashMap<>();
        var noFacility = new ArrayList<ProjectWarning>();
        Map<FacilityId, java.util.function.Function<TypeId, ActivityTerms>> read = new HashMap<>();
        for (var type : recipes.builtItems(project)) {
            var item = project.items().getOrDefault(type, ProjectItem.typed(type));
            if (item.source() == BlueprintSource.OWNED) {
                throw new OwnedBlueprintsNotAvailableException();
            }
            var facilityId = item.facility() != null ? item.facility() : config.defaultFacility();
            FacilityTerms facility = FacilityTerms.NONE;
            if (facilityId == null) {
                noFacility.add(new ProjectWarning(Kind.NO_FACILITY, type));
            } else {
                // the facility read once, and each item's terms its own: its rigs and its tax may differ
                var terms = read.computeIfAbsent(facilityId, key -> facilities.forActivity(viewer, key, IndustryActivity.MANUFACTURING)
                        .orElseThrow(FacilityNotFoundException::new)).apply(type);
                switch (terms) {
                    case ActivityTerms.Ready ready -> facility = ready.terms();
                    case ActivityTerms.MissingIndex ignored -> noFacility.add(new ProjectWarning(Kind.MISSING_COST_INDEX, type));
                    case ActivityTerms.NotOffered ignored -> noFacility.add(new ProjectWarning(Kind.NOT_OFFERED, type));
                }
            }
            var builder = new BuilderTerms(config.builder().industry(), config.builder().advancedIndustry(), productSkills(type, config.builder()),
                    config.builder().implantTimePercent());
            var policy = item.policy() != null ? item.policy() : config.defaultPolicy();
            builds.put(type, new ProjectBuild.Typed(new JobTerms(item.me(), item.te(), facility, builder),
                    item.blueprintCostPerRun(), policy));
        }
        var prices = project.prices();
        var side = config.priceSide();
        var adjusted = adjustedPrices.of(recipes.requiredTypes(project.products()));
        var costing = new ProjectCosting(recipes::recipeFor, type -> unitPrice(prices.get(type), side),
                type -> Optional.ofNullable(adjusted.get(type)), recipes::unitVolume);
        var comparison = costing.compareToLeastCost(
                new ProjectDefinition(project.products(), project.boughtParts(), builds, config.settings()));
        var warnings = new ArrayList<>(comparison.chosen().warnings());
        warnings.addAll(noFacility);
        return new Computed(project, adjusted, new ProjectCostResult(id, project.version(), recipes.sdeVersion(),
                oldestBoughtPrice(comparison.chosen(), prices), adjustedPrices.age().orElse(null), comparison, warnings));
    }

    /** The builder's level in each skill the item's blueprint requires that saves time. A skill with no level typed is level 0. */
    private java.util.List<ProductSkill> productSkills(TypeId type, ProjectBuilder builder) {
        return recipes.timeSkills(type).stream()
                .map(skill -> new ProductSkill(builder.level(skill.skill()), skill.percentPerLevel()))
                .toList();
    }

    private static Optional<BigDecimal> unitPrice(PlanPrice price, PriceSide side) {
        if (price == null) {
            return Optional.empty();
        }
        return side.unitPrice(price.sell(), price.buy());
    }

    /** The oldest price among the items that are bought, which is when the costing's prices were last taken. */
    private static Instant oldestBoughtPrice(ProjectCost cost, Map<TypeId, PlanPrice> prices) {
        return cost.bought().stream().map(item -> prices.get(item.type())).filter(Objects::nonNull)
                .map(PlanPrice::asOf).min(Instant::compareTo).orElse(null);
    }
}
