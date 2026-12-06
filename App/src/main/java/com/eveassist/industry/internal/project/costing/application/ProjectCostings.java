package com.eveassist.industry.internal.project.costing.application;

import com.eveassist.identity.Viewer;
import com.eveassist.industry.FacilityId;
import com.eveassist.industry.ProjectId;
import com.eveassist.industry.internal.costing.domain.BuilderTerms;
import com.eveassist.industry.internal.costing.domain.FacilityAnswer;
import com.eveassist.industry.internal.costing.domain.FacilityTerms;
import com.eveassist.industry.internal.costing.domain.InventedBuilds;
import com.eveassist.industry.internal.costing.domain.InventedCopy;
import com.eveassist.industry.internal.costing.domain.InventionCosting;
import com.eveassist.industry.internal.costing.domain.ResearchAnswers;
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
import com.eveassist.industry.internal.project.costing.domain.CheapestBuilds;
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
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.function.Function;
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
        var config = project.config();
        var prices = project.prices();
        var side = config.priceSide();
        var items = new java.util.LinkedHashMap<TypeId, ProjectItem>();
        for (var type : recipes.builtItems(project)) {
            var item = recipes.itemOf(project, type);
            if (item.source() == BlueprintSource.OWNED) {
                throw new OwnedBlueprintsNotAvailableException();
            }
            items.put(type, item);
        }
        var inventedTypes = items.values().stream().filter(item -> item.source() == BlueprintSource.INVENTED).map(ProjectItem::type).toList();
        var needed = new java.util.HashSet<>(recipes.requiredTypes(project.products()));
        needed.addAll(recipes.techOneMaterials(inventedTypes));
        var adjusted = adjustedPrices.of(needed);
        Function<TypeId, Optional<BigDecimal>> unitPrices = type -> unitPrice(prices.get(type), side);
        var inventions = inventedTypes.isEmpty() ? null : inventedBuilds(viewer, project, unitPrices, adjusted);

        Map<TypeId, ProjectBuild> builds = new HashMap<>();
        var added = new ArrayList<ProjectWarning>();
        Map<TypeId, List<InventedCopy>> copies = new java.util.LinkedHashMap<>();
        Map<TypeId, List<ProjectBuild>> ways = new java.util.LinkedHashMap<>();
        Map<FacilityId, Function<TypeId, ActivityTerms>> read = new HashMap<>();
        for (var item : items.values()) {
            var type = item.type();
            var facilityId = item.facility() != null ? item.facility() : config.defaultFacility();
            FacilityTerms facility = FacilityTerms.NONE;
            if (facilityId == null) {
                added.add(new ProjectWarning(Kind.NO_FACILITY, type));
            } else {
                // the facility read once, and each item's terms its own: its rigs and its tax may differ
                var terms = read.computeIfAbsent(facilityId, key -> facilities.forActivity(viewer, key, IndustryActivity.MANUFACTURING)
                        .orElseThrow(FacilityNotFoundException::new)).apply(type);
                switch (terms) {
                    case ActivityTerms.Ready ready -> facility = ready.terms();
                    case ActivityTerms.MissingIndex ignored -> added.add(new ProjectWarning(Kind.MISSING_COST_INDEX, type));
                    case ActivityTerms.NotOffered ignored -> added.add(new ProjectWarning(Kind.NOT_OFFERED, type));
                }
            }
            var builder = new BuilderTerms(config.builder().industry(), config.builder().advancedIndustry(), productSkills(type, config.builder()),
                    config.builder().implantTimePercent());
            var policy = item.policy() != null ? item.policy() : config.defaultPolicy();
            var typed = new ProjectBuild.Typed(new JobTerms(item.me(), item.te(), facility, builder), item.blueprintCostPerRun(), policy);
            if (item.source() != BlueprintSource.INVENTED) {
                builds.put(type, typed);
                continue;
            }
            var candidates = candidates(item, inventions.of(type), project.invention().researchFacility() != null, added);
            if (candidates.isEmpty()) {
                // costed as typed so that the rest can be, and blocked by the warning that says why
                builds.put(type, typed);
                continue;
            }
            var manufacturing = new JobTerms(item.me(), item.te(), facility, builder);
            var options = candidates.stream().map(copy -> {
                var way = InventedBuilds.way(copy, manufacturing);
                return (ProjectBuild) new ProjectBuild.Typed(way.terms(), way.blueprintCostPerRun(), policy, way.largestJob());
            }).toList();
            copies.put(type, candidates);
            builds.put(type, options.getFirst());
            if (options.size() > 1) {
                ways.put(type, options);
            }
        }

        var costing = new ProjectCosting(recipes::recipeFor, unitPrices, type -> Optional.ofNullable(adjusted.get(type)), recipes::unitVolume);
        Map<TypeId, InventedCopy> used = new HashMap<>();
        if (!ways.isEmpty()) {
            var start = new ProjectDefinition(project.products(), project.boughtParts(), builds, config.settings());
            CheapestBuilds.choose(costing, start, ways).forEach((type, index) -> builds.put(type, ways.get(type).get(index)));
        }
        for (var entry : copies.entrySet()) {
            var type = entry.getKey();
            var copy = ways.containsKey(type) ? entry.getValue().get(ways.get(type).indexOf(builds.get(type))) : entry.getValue().getFirst();
            used.put(type, copy);
            if (copy.techOneCopyBought()) {
                added.add(new ProjectWarning(Kind.CONTRACT_BLUEPRINT, type));
            } else if (inventions.of(type).copyingGap() != null) {
                added.add(new ProjectWarning(gapKind(inventions.of(type).copyingGap(), Kind.COPYING_MISSING_INDEX, Kind.COPYING_NOT_OFFERED), type));
            }
        }
        var comparison = costing.compareToLeastCost(
                new ProjectDefinition(project.products(), project.boughtParts(), builds, config.settings()));
        var warnings = new ArrayList<>(comparison.chosen().warnings());
        warnings.addAll(added);
        return new Computed(project, adjusted, new ProjectCostResult(id, project.version(), recipes.sdeVersion(),
                oldestBoughtPrice(comparison.chosen(), prices), adjustedPrices.age().orElse(null), comparison, warnings, used));
    }

    /**
     * The copies an invented item may be built from, by its decryptor choice, the cheapest run first: every priced one for
     * "cheapest", else the one chosen or the one with none. The warnings that the item is invented, and why it may not be built so as
     * costed, are added. Empty when it cannot be costed from a copy.
     */
    private static List<InventedCopy> candidates(
            ProjectItem item, InventedBuilds.Invention invention, boolean hasResearchFacility, List<ProjectWarning> warnings) {
        var type = item.type();
        warnings.add(new ProjectWarning(Kind.INVENTION_ESTIMATED, type));
        if (!hasResearchFacility) {
            warnings.add(new ProjectWarning(Kind.NO_RESEARCH_FACILITY, type));
        }
        if (invention.inventionGap() != null) {
            warnings.add(new ProjectWarning(gapKind(invention.inventionGap(), Kind.INVENTION_MISSING_INDEX, Kind.INVENTION_NOT_OFFERED), type));
        }
        if (invention.options().isEmpty()) {
            warnings.add(new ProjectWarning(Kind.UNOBTAINABLE_BLUEPRINT, type));
            return List.of();
        }
        var choice = item.decryptor();
        var wanted = invention.options().stream().filter(copy -> switch (choice.kind()) {
            case CHEAPEST -> true;
            case NONE -> copy.decryptor() == null;
            case CHOSEN -> copy.decryptor() != null && copy.decryptor().type().equals(choice.decryptor());
        }).toList();
        var priced = wanted.stream().filter(InventedCopy::priced).sorted(java.util.Comparator.comparing(InventedCopy::perRun)).toList();
        if (priced.isEmpty()) {
            // what has no price is named, as for a bought material
            wanted.stream().flatMap(copy -> copy.unpriced().stream()).distinct()
                    .forEach(material -> warnings.add(new ProjectWarning(Kind.UNPRICED_MATERIAL, material)));
        }
        return priced;
    }

    private static Kind gapKind(InventedBuilds.Gap gap, Kind missingIndex, Kind notOffered) {
        return gap == InventedBuilds.Gap.MISSING_INDEX ? missingIndex : notOffered;
    }

    /**
     * The invented copies of the project's invented items, from its own prices: datacores and decryptors at its price side, and a
     * Tech I copy copied from an original NPCs sell, or bought at the project's contract price of the blueprint. The research
     * facility's copying and invention terms are read once. Skills are all at V, as in the analysis.
     */
    private InventedBuilds inventedBuilds(Viewer viewer, Project project, Function<TypeId, Optional<BigDecimal>> unitPrices,
            Map<TypeId, BigDecimal> adjusted) {
        var researchFacility = project.invention().researchFacility();
        ResearchAnswers research = researchFacility == null ? null
                : new ResearchAnswers(answers(viewer, researchFacility, IndustryActivity.COPYING),
                        answers(viewer, researchFacility, IndustryActivity.INVENTION));
        Function<TypeId, Optional<InventionCosting.TechOneCopy>> techOneCopies = blueprint -> recipes.pricedFromContracts(blueprint)
                ? unitPrices.apply(blueprint).map(InventionCosting.TechOneCopy.Bought::new)
                : Optional.of(new InventionCosting.TechOneCopy.Copied());
        var costing = new InventionCosting(recipes::recipeOfBlueprint, unitPrices, type -> Optional.ofNullable(adjusted.get(type)),
                techOneCopies);
        return new InventedBuilds(recipes::inventionOf, recipes.decryptors(), recipes::recipeOfBlueprint, costing, research,
                InventionCosting.Skills.ALL_FIVE);
    }

    private Function<TypeId, FacilityAnswer> answers(Viewer viewer, FacilityId id, IndustryActivity activity) {
        var terms = facilities.forActivity(viewer, id, activity).orElseThrow(FacilityNotFoundException::new);
        var answers = new HashMap<TypeId, FacilityAnswer>();
        return type -> answers.computeIfAbsent(type, key -> switch (terms.apply(key)) {
            case ActivityTerms.Ready ready -> new FacilityAnswer.Terms(ready.terms());
            case ActivityTerms.MissingIndex ignored -> new FacilityAnswer.MissingIndex();
            case ActivityTerms.NotOffered ignored -> new FacilityAnswer.NotOffered();
        });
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
