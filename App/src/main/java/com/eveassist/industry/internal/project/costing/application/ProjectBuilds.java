package com.eveassist.industry.internal.project.costing.application;

import com.eveassist.identity.Viewer;
import com.eveassist.industry.FacilityId;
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
import com.eveassist.industry.internal.project.application.ProjectRecipes;
import com.eveassist.industry.internal.project.costing.domain.CheapestBuilds;
import com.eveassist.industry.internal.project.costing.domain.ProjectBuild;
import com.eveassist.industry.internal.project.costing.domain.ProjectCosting;
import com.eveassist.industry.internal.project.costing.domain.ProjectDefinition;
import com.eveassist.industry.internal.project.costing.domain.ProjectWarning;
import com.eveassist.industry.internal.project.costing.domain.ProjectWarning.Kind;
import com.eveassist.industry.internal.project.domain.BlueprintSource;
import com.eveassist.industry.internal.project.domain.PriceSide;
import com.eveassist.industry.internal.project.domain.Project;
import com.eveassist.industry.internal.project.domain.ProjectBuilder;
import com.eveassist.industry.internal.project.domain.ProjectItem;
import com.eveassist.market.AdjustedPriceService;
import com.eveassist.sde.TypeId;
import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.function.Function;
import org.springframework.stereotype.Service;

/**
 * How each item a project builds is made: the blueprint's ME and TE, the facility and builder terms, the split policy and,
 * for an invented item, the copies it is built from. Costing and project progress both start from this, so that they cannot
 * disagree. It reads the facilities as they are now and the stored adjusted prices, and asks ESI nothing.
 */
@Service
public class ProjectBuilds {

    private final ProjectRecipes recipes;
    private final FacilityJobTerms facilities;
    private final AdjustedPriceService adjustedPrices;

    ProjectBuilds(ProjectRecipes recipes, FacilityJobTerms facilities, AdjustedPriceService adjustedPrices) {
        this.recipes = recipes;
        this.facilities = facilities;
        this.adjustedPrices = adjustedPrices;
    }

    /**
     * @param builds     how each built item is made
     * @param invented   the invented copy each invented item is built from
     * @param warnings   what could not be applied, such as an item with no facility
     * @param adjusted   the stored adjusted prices of everything the project could need
     * @param unitPrices the project's own unit price of an item, at its price side
     */
    public record Builds(Map<TypeId, ProjectBuild> builds, Map<TypeId, InventedCopy> invented, List<ProjectWarning> warnings,
            Map<TypeId, BigDecimal> adjusted, Function<TypeId, Optional<BigDecimal>> unitPrices) {
    }

    /**
     * The builds of a project in either state.
     *
     * @throws OwnedBlueprintsNotAvailableException when an item is typed as owned
     */
    public Builds of(Viewer viewer, Project project) {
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
        return new Builds(builds, used, added, adjusted, unitPrices);
    }

    /**
     * The copies an invented item may be built from, by its decryptor choice, the cheapest run first: every priced one for
     * "cheapest", else the one chosen or the one with none. The warnings why it may not be built as costed are added. Empty when it cannot be costed from a copy.
     */
    private static List<InventedCopy> candidates(
            ProjectItem item, InventedBuilds.Invention invention, boolean hasResearchFacility, List<ProjectWarning> warnings) {
        var type = item.type();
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
}
