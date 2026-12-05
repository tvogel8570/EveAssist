package com.eveassist.industry.internal.project.quote.application;

import com.eveassist.identity.Viewer;
import com.eveassist.industry.FacilityId;
import com.eveassist.industry.ProjectId;
import com.eveassist.industry.internal.costing.domain.FacilityTerms;
import com.eveassist.industry.internal.facility.application.FacilityOverview;
import com.eveassist.industry.internal.facility.application.FacilityQueries;
import com.eveassist.industry.internal.facility.domain.FacilityService;
import com.eveassist.industry.internal.facility.domain.TaxCategory;
import com.eveassist.sde.IndustryActivity;
import com.eveassist.sde.SdeService;
import com.eveassist.industry.internal.project.application.ProjectChanged;
import com.eveassist.industry.internal.project.application.CostingFreshness;
import com.eveassist.industry.internal.project.application.ProjectChangedException;
import com.eveassist.industry.internal.project.application.ProjectNotFoundException;
import com.eveassist.industry.internal.project.application.ProjectRepository;
import com.eveassist.industry.internal.project.costing.application.CostingOutOfDateException;
import com.eveassist.industry.internal.project.costing.application.ProjectCostingRepository;
import com.eveassist.industry.internal.project.domain.ProjectLockedException;
import com.eveassist.industry.internal.project.domain.Project;
import java.time.Clock;
import java.util.HashMap;
import java.util.Map;
import java.util.Set;
import org.jmolecules.architecture.hexagonal.PrimaryPort;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Quotes: issuing one, making a new version from one, and deleting one. None of these asks ESI or costs anything: a quote is issued
 * from the costing already stored for the version the caller saw, so what was priced is what is quoted.
 */
@Service
@PrimaryPort
@Transactional
public class ProjectQuoting {

    private final ProjectRepository projects;
    private final ProjectCostingRepository costings;
    private final ProjectQuoteRepository quotes;
    private final FacilityQueries facilities;
    private final SdeService sde;
    private final com.eveassist.industry.internal.facility.application.FacilityJobTerms jobTerms;
    private final CostingFreshness freshness;
    private final QuoteLines quoteLines;
    private final Clock clock;

    ProjectQuoting(ProjectRepository projects, ProjectCostingRepository costings, ProjectQuoteRepository quotes,
            FacilityQueries facilities, SdeService sde, com.eveassist.industry.internal.facility.application.FacilityJobTerms jobTerms, CostingFreshness freshness, QuoteLines quoteLines, Clock clock) {
        this.projects = projects;
        this.costings = costings;
        this.quotes = quotes;
        this.facilities = facilities;
        this.sde = sde;
        this.jobTerms = jobTerms;
        this.freshness = freshness;
        this.quoteLines = quoteLines;
        this.clock = clock;
    }

    /**
     * Issues the next quote and locks the project. The project must be a Draft at the version the caller saw, and must have a stored costing
     * for that very version that can be quoted: if it was edited since it was costed the answer is {@link CostingOutOfDateException}
     * ("cost it again"), and if the costing has a warning that blocks a quote it is {@link NotQuotableException}. Nothing is costed here.
     */
    public QuoteIssued issue(Viewer viewer, IssueQuoteCommand command) {
        var project = projects.find(viewer, command.project()).orElseThrow(ProjectNotFoundException::new);
        if (!project.draft()) {
            throw new ProjectLockedException();
        }
        if (project.version() != command.expectedVersion()) {
            throw new ProjectChangedException();
        }
        if (command.expiresAt() != null && !command.expiresAt().isAfter(clock.instant())) {
            throw new InvalidQuoteException("The quote must expire in the future");
        }
        var costing = costings.findDraft(viewer, command.project()).orElseThrow(CostingOutOfDateException::new);
        if (!freshness.reasons(viewer, project, costing).isEmpty()) {
            throw new CostingOutOfDateException();
        }
        var price = costing.document().quote();
        if (!costing.quotable() || price == null) {
            throw new NotQuotableException();
        }
        var buyer = command.buyerName() != null ? command.buyerName() : project.config().buyerName();
        var note = command.note() != null ? command.note() : project.config().note();
        // what is quoted is what the Draft held, with the buyer and note the quote is issued with
        project.buyer(buyer, note);
        var snapshot = inputsOf(viewer, project);
        // the price of each product is fixed now, and the quote's total is what those lines add up to
        var shared = quoteLines.share(price.price(), snapshot);
        var inputs = snapshot.withUnitPrices(shared.lines().stream().map(QuoteFacts.Line::unitPrice).toList());
        var issued = quotes.issue(viewer, command.project(), command.expectedVersion(),
                new ProjectQuoteRepository.NewQuote(buyer, note, command.expiresAt(), price.mode(), shared.total(), inputs))
                .orElseThrow(ProjectChangedException::new);
        return new QuoteIssued(command.project(), issued.number(), issued.projectVersion(), issued.issuedAt());
    }

    /** What a quote of the project holds of its inputs, with the values of each facility it uses as they are now. */
    QuoteInputsV1 inputsOf(Viewer viewer, Project project) {
        var research = project.invention().researchFacility();
        return QuoteInputs.snapshot(project, termsOf(viewer, QuoteInputs.facilitiesOf(project),
                research == null ? Set.of() : Set.of(research)));
    }

    /**
     * Makes a Quoted project a Draft again, with the quote's inputs in place of the project's, and the quote as it was sent. The version
     * rises, so a costing made before is out of date, and there is none until the Draft is costed.
     */
    public NewVersion newVersionFrom(Viewer viewer, NewVersionCommand command) {
        var project = projects.find(viewer, command.project()).orElseThrow(ProjectNotFoundException::new);
        if (project.version() != command.expectedVersion()) {
            throw new ProjectChangedException();
        }
        if (project.draft()) {
            throw new ProjectNotQuotedException();
        }
        var inputs = quotes.findInputs(viewer, command.project(), command.number()).orElseThrow(QuoteNotFoundException::new);
        project.reopen();
        var restored = restore(viewer, project, inputs);
        var version = projects.save(viewer, project).orElseThrow(ProjectChangedException::new);
        return new NewVersion(new ProjectChanged(command.project(), version), restored.changedFacilities(), restored.goneFacilities());
    }

    /**
     * Deletes one quote with its costing and trace. If it was the only quote of a Quoted project, the project is a Draft again. The number
     * is not used again, so a number a buyer was given never means another quote.
     *
     * <p>Deleting the latest quote of a Quoted project that has an older one needs {@code then}: the project would otherwise be left with
     * the deleted quote's products beside the older quote's price. In every other case {@code then} is not looked at.
     */
    public QuoteDeleted deleteQuote(Viewer viewer, ProjectId id, int number, AfterDelete then) {
        // only the viewer's quotes are listed, so another account's is as missing as one that never was
        var numbers = quotes.list(viewer, id).stream().map(ProjectQuoteRepository.QuoteSummary::number).toList();
        if (!numbers.contains(number)) {
            throw new QuoteNotFoundException();
        }
        var project = projects.find(viewer, id).orElseThrow(ProjectNotFoundException::new);
        var latestOfSeveral = !project.draft() && numbers.size() > 1 && numbers.getLast() == number;
        if (latestOfSeveral && then == null) {
            throw new QuoteChoiceNeededException();
        }
        var deleted = quotes.delete(viewer, id, number).orElseThrow(QuoteNotFoundException::new);
        if (!latestOfSeveral) {
            return new QuoteDeleted(deleted.projectReopened());
        }
        project.reopen();
        if (then == AfterDelete.PREVIOUS) {
            restore(viewer, project, quotes.findInputs(viewer, id, numbers.get(numbers.size() - 2)).orElseThrow(QuoteNotFoundException::new));
            project.lock();
        }
        projects.save(viewer, project).orElseThrow(ProjectChangedException::new);
        return new QuoteDeleted(then == AfterDelete.DRAFT);
    }

    /** Puts a quote's inputs in place of a Draft's, and says what of them could not be restored as it was. */
    private QuoteInputs.Restored restore(Viewer viewer, Project project, QuoteInputsV1 inputs) {
        Set<FacilityId> quoted = new java.util.HashSet<>();
        Set<FacilityId> research = new java.util.HashSet<>();
        inputs.facilities().forEach(values -> {
            var id = new FacilityId(java.util.UUID.fromString(values.id()));
            quoted.add(id);
            if (values.research() != null) {
                research.add(id);
            }
        });
        var restored = QuoteInputs.restore(inputs, termsOf(viewer, quoted, research));
        project.replaceInputs(restored.products(), restored.boughtParts(), restored.items(), restored.prices(), restored.typedPrices(),
                restored.config(), restored.invention());
        return restored;
    }

    /**
     * What each facility of the viewer's that is asked for does now, and for those in {@code research}, what it does to copying and
     * invention as well. A facility that is not the viewer's, or is gone, is not in it.
     */
    private Map<FacilityId, QuoteInputs.FacilityState> termsOf(Viewer viewer, Set<FacilityId> ids, Set<FacilityId> research) {
        Map<FacilityId, QuoteInputs.FacilityState> states = new HashMap<>();
        facilities.overviews(viewer, ids).forEach((id, facility) -> {
            var state = state(facility, jobTerms.manufacturingBasis(viewer, id).orElseThrow());
            if (research.contains(id)) {
                state = state.withResearch(new QuoteInputs.ResearchState(activity(viewer, facility, IndustryActivity.COPYING),
                        activity(viewer, facility, IndustryActivity.INVENTION)));
            }
            states.put(id, state);
        });
        return states;
    }

    private QuoteInputs.ActivityState activity(Viewer viewer, FacilityOverview facility, IndustryActivity activity) {
        return new QuoteInputs.ActivityState(facility.services().stream().anyMatch(service -> service.runs(activity)),
                !facility.indices().containsKey(activity), jobTerms.basis(viewer, facility.id(), activity).orElseThrow());
    }

    private QuoteInputs.FacilityState state(FacilityOverview facility, FacilityTerms basis) {
        var band = facility.solarSystemId() == null ? facility.securityBand()
                : sde.solarSystem(facility.solarSystemId()).map(system -> system.band()).orElse(null);
        return new QuoteInputs.FacilityState(basis, facility.rigs().stream().map(rig -> rig.value()).toList(),
                band == null ? null : band.name().toLowerCase(java.util.Locale.ROOT),
                facility.services().stream().anyMatch(service -> service.runs(IndustryActivity.MANUFACTURING)),
                facility.taxes().getOrDefault(TaxCategory.MANUFACTURING_CAPITALS, java.math.BigDecimal.ZERO),
                facility.taxes().getOrDefault(TaxCategory.MANUFACTURING_SUPER_CAPITALS, java.math.BigDecimal.ZERO),
                !facility.indices().containsKey(IndustryActivity.MANUFACTURING));
    }
}
