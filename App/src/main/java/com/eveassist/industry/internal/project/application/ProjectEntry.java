package com.eveassist.industry.internal.project.application;

import com.eveassist.industry.internal.project.progress.application.JobFetcher;
import com.eveassist.industry.internal.project.progress.application.ProjectContainerRepository;
import com.eveassist.identity.Viewer;
import com.eveassist.inventory.CorporationFetchQueue;
import com.eveassist.industry.internal.costing.application.InventionInputs;
import com.eveassist.industry.ProjectId;
import com.eveassist.industry.internal.costing.domain.PlanProduct;
import com.eveassist.industry.internal.project.costing.application.NothingToCostException;
import com.eveassist.industry.internal.project.costing.application.ProjectCostRun;
import com.eveassist.industry.internal.project.costing.application.ProjectCostings;
import com.eveassist.industry.internal.project.domain.Project;
import com.eveassist.industry.internal.project.domain.ProjectLockedException;
import com.eveassist.industry.internal.shared.application.UnknownProductException;
import com.eveassist.market.AdjustedPriceService;
import com.eveassist.market.JitaQuotes;
import com.eveassist.sde.TypeId;
import java.util.ArrayList;
import java.util.HashSet;
import org.jmolecules.architecture.hexagonal.PrimaryPort;
import org.springframework.stereotype.Service;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;

/**
 * Project actions that may start an ESI fetch. A project's prices change only when the developer asks for it, or when a product is
 * added whose items the project has no price for. The fetch runs between two short transactions, so no database connection is
 * held while ESI is being asked. A quoted project is refused before ESI is asked at all.
 */
@Service
@PrimaryPort
public class ProjectEntry {

    private final ProjectRepository projects;
    private final ProjectRecipes recipes;
    private final ProjectEditing editing;
    private final InventionInputs inventions;
    private final AdjustedPriceService adjustedPrices;
    private final ProjectCostings costings;
    private final CorporationFetchQueue corporationFetches;
    private final TransactionTemplate reading;

    private final ProjectContainerRepository containerLinks;
    private final JobFetcher jobFetcher;

    ProjectEntry(ProjectRepository projects, ProjectRecipes recipes, ProjectEditing editing, InventionInputs inventions,
            AdjustedPriceService adjustedPrices, ProjectCostings costings, CorporationFetchQueue corporationFetches,
            PlatformTransactionManager transactions, ProjectContainerRepository containerLinks,
            JobFetcher jobFetcher) {
        this.containerLinks = containerLinks;
        this.jobFetcher = jobFetcher;
        this.corporationFetches = corporationFetches;
        this.projects = projects;
        this.recipes = recipes;
        this.editing = editing;
        this.inventions = inventions;
        this.adjustedPrices = adjustedPrices;
        this.costings = costings;
        this.reading = new TransactionTemplate(transactions);
        this.reading.setReadOnly(true);
    }

    /**
     * Queues the reads the project's progress is worked out from, when the page is opened and on its Refresh button,
     * which also asks for container names again. It returns at once, and works for a project in either state.
     */
    public void refreshProgress(Viewer viewer, ProjectId id, boolean rereadNames) {
        if (reading.execute(status -> projects.meta(viewer, id)).isEmpty()) {
            throw new ProjectNotFoundException();
        }
        corporationFetches.refresh(viewer, rereadNames);
        // jobs are matched to containers, so a project with none has nothing to read them for
        if (!containerLinks.of(viewer, id).isEmpty()) {
            jobFetcher.refresh(viewer, rereadNames);
        }
    }

    /**
     * Fetches prices for the items the new product brings in that the project has none for, and only those. A product that was
     * removed and is added again was priced out with it, so it is priced again here.
     */
    public ProjectChanged addProduct(Viewer viewer, AddProjectProductCommand command) {
        var project = loadDraft(viewer, command.project());
        if (!recipes.isBuildable(command.type())) {
            throw new UnknownProductException();
        }
        var products = new ArrayList<>(project.products());
        products.add(new PlanProduct(command.type(), command.quantity()));
        var missing = new HashSet<>(recipes.requiredTypes(products));
        missing.removeAll(project.prices().keySet());
        var fetched = currentPrices(missing);
        var changed = editing.addProduct(viewer, command, fetched.quotes());
        // a job that made nothing any project needed was not kept, and may make the new product or a part of it
        jobFetcher.forget(viewer);
        return changed;
    }

    /**
     * Gives up the price the user typed for an item and takes the market's in its place, which is fetched here (ESI is asked, as for any new price). An item the market
     * has no price for ends up with none, which the costing then says.
     */
    public ProjectChanged useMarketPrice(Viewer viewer, UseMarketPriceCommand command) {
        loadDraft(viewer, command.project());
        var fetched = currentPrices(java.util.Set.of(command.type()));
        return editing.useMarketPrice(viewer, command, java.util.Optional.ofNullable(fetched.quotes().get(command.type())));
    }

    /** Fetches current prices for everything the project could need. Items ESI cannot answer for keep their old price. */
    public ProjectPriceRefresh refreshPrices(Viewer viewer, ProjectId id) {
        var project = loadDraft(viewer, id);
        var fetched = currentPrices(recipes.requiredTypes(project.products()));
        var changed = editing.replacePrices(viewer, id, project.version(), fetched.quotes());
        return new ProjectPriceRefresh(changed, fetched.failed().keySet().stream().map(recipes::name).sorted().toList());
    }

    /**
     * Costs the project and stores the costing and its trace, which is the one thing that is on request only. The adjusted prices are refreshed first (a call to ESI only
     * when its hour is up), and if that fails the costing uses the ones that are stored and the result says so. A quoted project and a
     * project with no product are refused before ESI is asked.
     */
    public ProjectCostRun cost(Viewer viewer, ProjectId id) {
        var project = loadDraft(viewer, id);
        if (project.products().isEmpty()) {
            throw new NothingToCostException();
        }
        var refresh = adjustedPrices.refresh();
        return new ProjectCostRun(costings.costAndStore(viewer, id), refresh.problem());
    }

    /**
     * Starts a project from a plan and costs it at once, so the page opens with numbers (decided with the developer on 2026-11-25).
     * A plan with nothing to build leaves the project uncosted, and the project exists either way.
     */
    public ProjectChanged startAndCost(Viewer viewer, StartProjectCommand command) {
        var started = fetchMissingPrices(viewer, editing.start(viewer, command));
        try {
            cost(viewer, started.project());
        } catch (NothingToCostException nothing) {
            // an empty plan: the page says "not costed yet", and the developer adds products first
        }
        return started;
    }

    /**
     * Starts a project from the items of a market analysis and costs it at once, as {@link #startAndCost} does for a plan. The items
     * are checked before ESI is asked, and the prices of everything the project needs are fetched, between the two transactions,
     * since a project started this way has none. They are current prices, not the analysis's, so the project's cost can differ a
     * little from the analysis's, which the project keeps as figures to compare with.
     */
    public ProjectChanged startFromItemsAndCost(Viewer viewer, StartProjectFromItemsCommand command) {
        if (!command.items().stream().allMatch(offer -> recipes.isBuildable(offer.type()))) {
            throw new UnknownProductException();
        }
        var products = command.items().stream().map(offer -> new PlanProduct(offer.type(), offer.quantity())).toList();
        var started = editing.startFrom(viewer, command, currentPrices(recipes.requiredTypes(products)).quotes());
        try {
            cost(viewer, started.project());
        } catch (NothingToCostException nothing) {
            // nothing to build in the items offered: the page says "not costed yet"
        }
        return started;
    }

    /**
     * Fetches the prices a project needs that it has none for: after a start, what invention takes, which a plan does not price
     * (datacores, decryptors and Tech I copies from contracts). Nothing is asked when nothing is missing.
     */
    private ProjectChanged fetchMissingPrices(Viewer viewer, ProjectChanged project) {
        var loaded = loadDraft(viewer, project.project());
        var missing = new HashSet<>(recipes.requiredTypes(loaded.products()));
        missing.removeAll(loaded.prices().keySet());
        var fetched = currentPrices(missing);
        if (fetched.quotes().isEmpty()) {
            return project;
        }
        return editing.replacePrices(viewer, project.project(), project.version(), fetched.quotes());
    }

    /**
     * The current prices of these items: from Jita's orders, and for a Tech I blueprint no NPC sells, the price per run of an ME 0 /
     * TE 0 copy on contracts, the same on both sides, as the analysis prices the copy an invention attempt uses. A blueprint no
     * contract offers has no price, and is not counted as failed: there is nothing to ask again.
     */
    private JitaQuotes currentPrices(java.util.Collection<TypeId> types) {
        return inventions.currentPrices(types);
    }

    private Project loadDraft(Viewer viewer, ProjectId id) {
        var project = reading.execute(status -> projects.find(viewer, id)).orElseThrow(ProjectNotFoundException::new);
        if (!project.draft()) {
            throw new ProjectLockedException();
        }
        return project;
    }
}
