package com.eveassist.industry.internal.project.application;

import com.eveassist.industry.internal.costing.domain.PlanProduct;
import java.math.RoundingMode;
import java.math.BigDecimal;
import com.eveassist.industry.internal.project.quote.application.QuoteLines;
import com.eveassist.identity.Viewer;
import com.eveassist.industry.ProjectId;
import com.eveassist.industry.internal.facility.application.FacilityOverview;
import com.eveassist.industry.internal.facility.application.FacilityRepository;
import com.eveassist.industry.internal.project.costing.application.CostingStaleness;
import com.eveassist.industry.internal.project.costing.application.CostingView;
import com.eveassist.industry.internal.project.costing.application.ProjectCostingRepository;
import com.eveassist.industry.internal.project.costing.application.StoredCosting;
import com.eveassist.industry.internal.project.domain.Project;
import com.eveassist.industry.internal.project.quote.application.ProjectQuoteRepository;
import com.eveassist.sde.ItemType;
import com.eveassist.sde.SdeService;
import com.eveassist.sde.TypeId;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import org.jmolecules.architecture.hexagonal.PrimaryPort;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * The reads a project's pages need. They change nothing and never recalculate a costing: costing is on request only, and what these show
 * is what was stored, with whether it may be out of date.
 */
@Service
@PrimaryPort
@Transactional(readOnly = true)
public class ProjectQueries {

    private final ProjectRepository projects;
    private final FacilityRepository facilities;
    private final ProjectCostingRepository costings;
    private final ProjectQuoteRepository quotes;
    private final ProjectRecipes recipes;
    private final SdeService sde;
    private final CostingFreshness freshness;
    private final QuoteLines quoteLines;

    ProjectQueries(ProjectRepository projects, FacilityRepository facilities, ProjectCostingRepository costings,
            ProjectQuoteRepository quotes, ProjectRecipes recipes, SdeService sde,
            CostingFreshness freshness, QuoteLines quoteLines) {
        this.projects = projects;
        this.facilities = facilities;
        this.costings = costings;
        this.quotes = quotes;
        this.recipes = recipes;
        this.sde = sde;
        this.freshness = freshness;
        this.quoteLines = quoteLines;
    }

    /** The viewer's active projects. */
    public List<ProjectOverview> overviews(Viewer viewer) {
        return overviews(viewer, false);
    }

    /** The viewer's projects; with {@code includeArchived} the archived ones too, after the active ones. */
    public List<ProjectOverview> overviews(Viewer viewer, boolean includeArchived) {
        return projects.overviews(viewer, sde.version(), includeArchived);
    }

    /** The viewer's facilities, for choosing one. */
    public List<FacilityOverview> facilities(Viewer viewer) {
        return facilities.list(viewer);
    }

    /** What to build, found by name, for adding a product. */
    public List<ItemType> searchProducts(Viewer viewer, String text) {
        return sde.searchBuildable(text, 12);
    }

    /** Everything the project's page shows. Another account's project looks the same as a missing one. */
    public ProjectDetails details(Viewer viewer, ProjectId id) {
        var project = projects.find(viewer, id).orElseThrow(ProjectNotFoundException::new);
        var meta = projects.meta(viewer, id).orElseThrow(ProjectNotFoundException::new);
        var viewersFacilities = facilities.list(viewer);
        var projectQuotes = quotes.list(viewer, id);
        var costing = costing(viewer, project, viewersFacilities, projectQuotes);
        return new ProjectDetails(id, project.name(), project.version(), project.status(), project.archived(),
                project.lastQuoteNumber(), meta.createdAt(), meta.sourcePlanName(), project.config(),
                project.products().stream().map(product -> new ProjectDetails.ProductLine(product.type().value(),
                        recipes.name(product.type()), product.quantity())).toList(),
                parts(project, costing),
                items(project), viewersFacilities, projectQuotes, costing,
                warningTypeNames(costing), typedPrices(project), skills(project),
                buyerFigures(project, costing, projectQuotes), project.invention().researchFacility(),
                recipes.decryptors().stream().map(decryptor -> new ProjectDetails.Choice(decryptor.type().value(),
                        recipes.name(decryptor.type()))).sorted(java.util.Comparator.comparing(ProjectDetails.Choice::name)).toList(),
                viewersFacilities.stream().filter(facility -> !facility.researches()).map(FacilityOverview::id).collect(java.util.stream.Collectors.toSet()));
    }

    private List<ProjectDetails.PartLine> parts(Project project, CostingView costing) {
        var needed = new HashMap<Integer, Long>();
        if (costing != null) {
            costing.costing().document().jobs().forEach(job -> job.materials()
                    .forEach(material -> needed.merge(material.type(), material.quantity(), Long::sum)));
        }
        var byProduct = project.products().stream()
                .map(product -> Map.entry(recipes.name(product.type()), recipes.partsOf(product, project.boughtParts()))).toList();
        return recipes.visibleParts(project).stream().map(type -> new ProjectDetails.PartLine(type.value(), recipes.name(type),
                project.boughtParts().contains(type),
                byProduct.stream().filter(product -> product.getValue().contains(type)).map(Map.Entry::getKey).sorted().toList(),
                needed.get(type.value()))).toList();
    }

    /** The items a project can be given as a product. Refused for a project that is not the viewer's, so that the search is only part of its page. */
    public List<ItemType> searchProducts(Viewer viewer, ProjectId id, String text) {
        projects.find(viewer, id).orElseThrow(ProjectNotFoundException::new);
        return sde.searchBuildable(text, 12);
    }

    /** The prices the user typed, by the item's name. */
    private List<ProjectDetails.TypedPrice> typedPrices(Project project) {
        return project.typedPrices().stream().map(type -> {
            var price = project.prices().get(type);
            return new ProjectDetails.TypedPrice(type.value(), recipes.name(type), price.sell(), price.asOf());
        }).sorted(java.util.Comparator.comparing(ProjectDetails.TypedPrice::name)).toList();
    }

    /**
     * The names of the types the costing's warnings are about, which can be a material the project does not build, and of the Tech I
     * blueprints and decryptors its invented copies came from.
     */
    private Map<Integer, String> warningTypeNames(CostingView costing) {
        Map<Integer, String> names = new HashMap<>();
        if (costing != null) {
            for (var warning : costing.costing().document().warnings()) {
                names.computeIfAbsent(warning.type(), type -> recipes.name(new TypeId(type)));
            }
            for (var invented : costing.costing().document().invented()) {
                names.computeIfAbsent(invented.source(), type -> recipes.name(new TypeId(type)));
                if (invented.decryptor() != null) {
                    names.computeIfAbsent(invented.decryptor(), type -> recipes.name(new TypeId(type)));
                }
            }
        }
        return names;
    }

    /** Every item the project builds, the products first. An item with nothing chosen for it is shown as it will be costed. */
    private List<ProjectDetails.ItemLine> items(Project project) {
        var lines = new ArrayList<ProjectDetails.ItemLine>();
        for (var type : recipes.builtItems(project)) {
            var chosen = project.items().get(type);
            var item = recipes.itemOf(project, type);
            lines.add(new ProjectDetails.ItemLine(type.value(), recipes.name(type), recipes.groupName(type), project.hasProduct(type),
                    chosen != null, item.source().name().toLowerCase(java.util.Locale.ROOT), item.me(), item.te(),
                    item.blueprintCostPerRun(), item.facility(), item.policy(), item.decryptor(), recipes.invented(type)));
        }
        return lines;
    }

    /** The time-saving skills that the blueprints of the built items require, each once, by name, with the builder's level. */
    private List<ProjectDetails.SkillLine> skills(Project project) {
        return recipes.builtItems(project).stream().flatMap(type -> recipes.timeSkills(type).stream()).distinct()
                .map(skill -> new ProjectDetails.SkillLine(skill.skill().value(), recipes.name(skill.skill()),
                        project.config().builder().level(skill.skill()), skill.percentPerLevel()))
                .sorted(java.util.Comparator.comparing(ProjectDetails.SkillLine::name))
                .toList();
    }

    /** The Draft's own latest costing with why it may be out of date, or a Quoted project's latest quote's costing, which is frozen. */
    /** The quoted price of a locked project, or what a quote of a current Draft would come to. */
    private BuyerFigures buyerFigures(Project project, CostingView view, List<ProjectQuoteRepository.QuoteSummary> projectQuotes) {
        var calculated = view == null ? null : view.costing().document().quote();
        if (calculated == null) {
            return null;
        }
        if (view.current() && !view.frozen()) {
            return figures(quoteLines.buyerTotal(calculated.price(), project), project.products(), view);
        }
        if (view.frozen()) {
            return figures(projectQuotes.getLast().price(), project.products(), view);
        }
        return new BuyerFigures(calculated.price(), calculated.pricePerUnit(), calculated.profit(), calculated.realizedMarginPercent());
    }

    private static BuyerFigures figures(BigDecimal price, List<PlanProduct> products, CostingView view) {
        var units = BigDecimal.valueOf(products.stream().mapToLong(PlanProduct::quantity).sum());
        var profit = price.subtract(view.costing().document().deliveredCost());
        return new BuyerFigures(price, price.divide(units, 2, RoundingMode.HALF_UP), profit,
                price.signum() == 0 ? BigDecimal.ZERO : profit.multiply(BigDecimal.valueOf(100)).divide(price, 4, RoundingMode.HALF_UP));
    }

    private CostingView costing(Viewer viewer, Project project, List<FacilityOverview> viewersFacilities,
            List<ProjectQuoteRepository.QuoteSummary> projectQuotes) {
        if (!project.draft()) {
            if (projectQuotes.isEmpty()) {
                return null;
            }
            var latest = projectQuotes.getLast().number();
            return quotes.findCosting(viewer, project.id(), latest).map(costing -> new CostingView(costing, true, latest, List.of()))
                    .orElse(null);
        }
        Optional<StoredCosting> stored = costings.findDraft(viewer, project.id());
        return stored.map(costing -> new CostingView(costing, false, 0, freshness.reasons(viewer, project, costing, viewersFacilities))).orElse(null);
    }
}
