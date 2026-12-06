package com.eveassist.industry.internal.analysis.application;

import com.eveassist.identity.Viewer;
import com.eveassist.industry.AnalysisId;
import com.eveassist.industry.internal.analysis.domain.AnalysisSettings;
import com.eveassist.industry.internal.analysis.domain.BlueprintOffer;
import com.eveassist.industry.internal.analysis.domain.ItemWarning;
import com.eveassist.industry.internal.analysis.domain.ItemEvaluation;
import com.eveassist.industry.internal.analysis.domain.ItemResult;
import com.eveassist.industry.internal.analysis.domain.ItemRules;
import com.eveassist.industry.internal.costing.domain.Costing;
import com.eveassist.industry.internal.costing.domain.FacilityTerms;
import com.eveassist.industry.internal.costing.domain.LineCost;
import com.eveassist.industry.internal.costing.domain.PlanProduct;
import com.eveassist.industry.internal.facility.application.FacilityNotFoundException;
import com.eveassist.industry.internal.facility.application.ActivityTerms;
import com.eveassist.industry.internal.facility.application.FacilityJobTerms;
import com.eveassist.industry.internal.costing.application.TechOneCopies;
import com.eveassist.industry.internal.costing.domain.FacilityAnswer;
import com.eveassist.industry.internal.costing.domain.ResearchAnswers;
import com.eveassist.sde.IndustryActivity;
import com.eveassist.industry.internal.project.domain.PriceSide;
import com.eveassist.market.AdjustedPriceService;
import com.eveassist.market.HistoryFigures;
import com.eveassist.market.MarketHistoryService;
import com.eveassist.market.PriceSnapshotService;
import com.eveassist.market.SnapshotQuote;
import com.eveassist.market.SnapshotQuotes;
import com.eveassist.sde.MarketProduct;
import com.eveassist.sde.SdeService;
import com.eveassist.sde.TypeId;
import java.math.BigDecimal;
import java.time.Clock;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.function.Function;
import java.util.stream.Collectors;
import org.jmolecules.architecture.hexagonal.PrimaryPort;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;

/**
 * Runs an analysis while the caller waits. It costs from the stored price snapshot. The adjusted prices are refreshed
 * first, as when a project is costed, because nothing else keeps them current; ESI keeps them for an hour. Not
 * transactional: no database connection is held while ESI is asked or while items are costed, and the result is replaced
 * in one transaction.
 */
@Service
@PrimaryPort
public class AnalysisRuns {

    private static final Logger log = LoggerFactory.getLogger(AnalysisRuns.class);
    private static final BigDecimal WARN_AT = new BigDecimal("1.3");

    private final AnalysisRepository analyses;
    private final FacilityJobTerms facilities;
    private final SdeService sde;
    private final PriceSnapshotService prices;
    private final AdjustedPriceService adjustedPrices;
    private final MarketHistoryService history;
    private final BlueprintOffers blueprints;
    private final TechOneCopies techOneCopies;
    private final Clock clock;
    private final Set<AnalysisId> running = ConcurrentHashMap.newKeySet();

    AnalysisRuns(AnalysisRepository analyses, FacilityJobTerms facilities, SdeService sde, PriceSnapshotService prices,
            AdjustedPriceService adjustedPrices, MarketHistoryService history, BlueprintOffers blueprints, TechOneCopies techOneCopies,
            Clock clock) {
        this.analyses = analyses;
        this.facilities = facilities;
        this.sde = sde;
        this.prices = prices;
        this.adjustedPrices = adjustedPrices;
        this.history = history;
        this.blueprints = blueprints;
        this.techOneCopies = techOneCopies;
        this.clock = clock;
    }

    /** @return how many items the result has */
    public int run(Viewer viewer, AnalysisId id) {
        var analysis = analyses.find(viewer, id).orElseThrow(AnalysisNotFoundException::new).analysis();
        if (!running.add(id)) {
            throw new AnalysisAlreadyRunningException();
        }
        try {
            var settings = analysis.settings();
            // the result is of this time: a facility changed from here on may not be in it
            var asAt = clock.instant();
            var facility = facilityAnswers(viewer, settings);
            var research = researchAnswers(viewer, settings);
            var products = sde.marketProductsUnder(analysis.branches()).stream()
                    .filter(product -> sde.productKind(product.type()).filter(ItemRules::ranked).isPresent())
                    .map(MarketProduct::type).toList();
            var inventions = products.stream().flatMap(product -> sde.inventionOf(product).stream()).toList();
            var needed = new java.util.HashSet<>(everythingNeeded(products));
            needed.addAll(inventionNeeds(inventions));
            var snapshot = prices.jita(needed);
            if (snapshot.asOf() == null) {
                throw new MarketDataNotReadyException();
            }
            adjustedPrices.refresh();
            var adjusted = adjustedPrices.of(needed);
            var started = System.nanoTime();
            var offers = blueprints.forOneRun();
            var copies = techOneCopies.of(inventions.stream()
                    .flatMap(invention -> invention.sources().stream().map(source -> source.blueprint())).collect(Collectors.toSet()));
            var evaluation = new ItemEvaluation(settings, facility, research,
                    inputs(settings, snapshot, adjusted, offers, copies));
            var traded = history.figures(products);
            var items = products.stream().map(evaluation::evaluate)
                    .map(result -> stored(result, settings, traded.get(result.type()), offers, snapshot.quotes().get(result.type()), snapshot.asOf()))
                    .toList();
            var run = new RunInfo(asAt, analysis.version(), sde.version(), facility != null, settings.researchFacility() != null,
                    snapshot.asOf());
            if (!analyses.saveResult(viewer, id, run, items)) {
                throw new AnalysisChangedException();
            }
            log.info("Analysis {} ran: {} items, {} of them invented, in {} ms", id.value(), items.size(), inventions.size(),
                    (System.nanoTime() - started) / 1_000_000);
            return items.size();
        } finally {
            running.remove(id);
        }
    }

    /**
     * What the facility gives each item's manufacturing job, read once for the run and kept for each item, or null when
     * none is chosen: its terms for the product (its rigs and the product's tax among them), or a gap.
     */
    private Function<TypeId, FacilityAnswer> facilityAnswers(Viewer viewer, AnalysisSettings settings) {
        if (settings.facility() == null) {
            return null;
        }
        var terms = facilities.forActivity(viewer, settings.facility(), IndustryActivity.MANUFACTURING)
                .orElseThrow(FacilityNotFoundException::new);
        var answers = new java.util.HashMap<TypeId, FacilityAnswer>();
        return type -> answers.computeIfAbsent(type, key -> switch (terms.apply(key)) {
            case ActivityTerms.Ready ready -> new FacilityAnswer.Terms(ready.terms());
            case ActivityTerms.MissingIndex ignored -> new FacilityAnswer.MissingIndex();
            case ActivityTerms.NotOffered ignored -> new FacilityAnswer.NotOffered();
        });
    }

    /**
     * What the research facility gives copying and invention, read once for the run and kept for each product, or null
     * when none is chosen.
     */
    private ResearchAnswers researchAnswers(Viewer viewer, AnalysisSettings settings) {
        if (settings.researchFacility() == null) {
            return null;
        }
        return new ResearchAnswers(answers(viewer, settings.researchFacility(), IndustryActivity.COPYING),
                answers(viewer, settings.researchFacility(), IndustryActivity.INVENTION));
    }

    private Function<TypeId, FacilityAnswer> answers(Viewer viewer, com.eveassist.industry.FacilityId id, IndustryActivity activity) {
        var terms = facilities.forActivity(viewer, id, activity).orElseThrow(FacilityNotFoundException::new);
        var answers = new java.util.HashMap<TypeId, FacilityAnswer>();
        return type -> answers.computeIfAbsent(type, key -> switch (terms.apply(key)) {
            case ActivityTerms.Ready ready -> new FacilityAnswer.Terms(ready.terms());
            case ActivityTerms.MissingIndex ignored -> new FacilityAnswer.MissingIndex();
            case ActivityTerms.NotOffered ignored -> new FacilityAnswer.NotOffered();
        });
    }

    /**
     * What inventing reads prices for: the datacores and decryptors, at the material side, and the materials of each Tech I
     * product, whose adjusted prices give the copying job's fee.
     */
    private Set<TypeId> inventionNeeds(List<com.eveassist.sde.InventionRecipe> inventions) {
        var needs = new java.util.HashSet<TypeId>();
        if (inventions.isEmpty()) {
            return needs;
        }
        sde.decryptors().forEach(decryptor -> needs.add(decryptor.type()));
        for (var invention : inventions) {
            for (var source : invention.sources()) {
                source.datacores().forEach(datacore -> needs.add(datacore.material()));
                sde.recipeOfBlueprint(source.blueprint())
                        .ifPresent(recipe -> recipe.materials().forEach(material -> needs.add(material.material())));
            }
        }
        return needs;
    }

    /** The products and everything below them, bought or built, since which is chosen as they are costed. */
    private Set<TypeId> everythingNeeded(List<TypeId> products) {
        if (products.isEmpty()) {
            return Set.of();
        }
        return new Costing(sde::recipeFor, type -> Optional.empty())
                .cost(products.stream().map(product -> new PlanProduct(product, 1)).toList())
                .lines().stream().map(LineCost::type).collect(Collectors.toUnmodifiableSet());
    }

    private ItemEvaluation.Inputs inputs(AnalysisSettings settings, SnapshotQuotes snapshot,
            Map<TypeId, BigDecimal> adjusted, Function<TypeId, BlueprintOffer> offers,
            Function<TypeId, Optional<com.eveassist.industry.internal.costing.domain.InventionCosting.TechOneCopy>> techOneCopies) {
        return new ItemEvaluation.Inputs(sde::recipeFor, sde::productKind, sde::timeSkillsOf,
                type -> price(snapshot, type, settings.materialPrice()),
                type -> price(snapshot, type, settings.selling().side()),
                type -> Optional.ofNullable(adjusted.get(type)), sde::unitVolume, offers,
                new ItemEvaluation.Inventions(sde::inventionOf, sde.decryptors(), sde::recipeOfBlueprint, techOneCopies));
    }

    private static Optional<BigDecimal> price(SnapshotQuotes snapshot, TypeId type, PriceSide side) {
        var quote = snapshot.quotes().get(type);
        return quote == null ? Optional.empty() : side.unitPrice(quote.sell(), quote.buy());
    }

    private AnalysisResultItem stored(ItemResult result, AnalysisSettings settings, HistoryFigures figures,
            Function<TypeId, BlueprintOffer> offers, SnapshotQuote quote, java.time.Instant pricesAsOf) {
        var cost = result.cost();
        var warnings = new ArrayList<>(result.warnings());
        if (aboveTraded(result.salePrice(), figures)) {
            warnings.add(new ItemWarning(ItemWarning.Kind.PRICE_ABOVE_TRADED, result.type()));
        }
        var row = new AnalysisRow(result.type().value(), name(result.type()), result.runs(), result.units(), result.salePrice(),
                result.costPerUnit(), result.profitPerUnit(), result.marginPercent(), result.seconds(),
                figures == null ? null
                        : new AnalysisRow.Traded(figures.daysTraded(), figures.unitsPerDay(), figures.iskPerDay()),
                // the item's own blueprint, offered by no one or, for an invented one, from a Tech I copy no one offers
                result.warnings().stream().anyMatch(warning -> warning.kind() == ItemWarning.Kind.UNOBTAINABLE_BLUEPRINT
                        && warning.type().equals(result.type())),
                warnings.stream()
                        .map(warning -> new AnalysisRow.Warning(warning.kind(), warning.type().value(), name(warning.type())))
                        .toList(),
                result.inventionSeconds());
        var lines = cost.lines().stream()
                .map(line -> new AnalysisBreakdownV1.Line(line.component().name(), line.amount())).toList();
        var bought = cost.bought().stream()
                .map(item -> new AnalysisBreakdownV1.Bought(item.type().value(), name(item.type()), item.quantity(),
                        item.unitPrice(), item.cost()))
                .toList();
        var built = cost.demands().stream().map(demand -> {
            // the terms its jobs were costed with, which a contract's blueprint changes
            var jobs = cost.jobs().stream().filter(job -> job.job().product().equals(demand.type())).toList();
            var efficiency = jobs.stream().findFirst().orElseThrow().terms();
            // what a run was charged for the blueprint, so that a project started from the item can be costed the same way
            var jobRuns = jobs.stream().mapToLong(job -> job.job().runs()).sum();
            var blueprintCost = jobs.stream().map(job -> job.blueprintCost()).reduce(BigDecimal.ZERO, BigDecimal::add);
            var perRun = jobRuns == 0 ? BigDecimal.ZERO
                    : blueprintCost.divide(BigDecimal.valueOf(jobRuns), 6, java.math.RoundingMode.HALF_UP).stripTrailingZeros();
            return new AnalysisBreakdownV1.Built(demand.type().value(), name(demand.type()), demand.unitsNeeded(),
                    demand.unitsMade(), demand.runsNeeded(), efficiency.me(), efficiency.te(),
                    offers.apply(demand.type()).pricedAt(), perRun.signum() == 0 ? BigDecimal.ZERO : perRun);
        }).toList();
        return new AnalysisResultItem(row,
                new AnalysisBreakdownV1(lines, bought, built, result.salePrice(), settings.fees().percent(),
                        settings.fees().flatFee(), invented(result), market(result, settings, figures, quote, pricesAsOf)));
    }

    /** What the market said of the item's sale price: its sell depth, its history, and the margin at the prices they give. */
    private static AnalysisBreakdownV1.Market market(ItemResult result, AnalysisSettings settings, HistoryFigures figures,
            SnapshotQuote quote, java.time.Instant pricesAsOf) {
        var depth = quote == null ? null : quote.depth();
        var traded = figures == null ? null : figures.averagePrice();
        var lowest = depth == null ? null : depth.outsideLowestSell();
        var cost = result.costPerUnit();
        Function<BigDecimal, BigDecimal> marginAt = price -> cost == null || price == null || price.signum() <= 0 ? null
                : settings.fees().sale(price, cost, result.units()).marginPercent();
        return new AnalysisBreakdownV1.Market(pricesAsOf, depth == null ? null : depth.hubSellOrders(), depth == null ? null : depth.sellPriceSetAt(),
                lowest, depth == null ? null : depth.outsideUnitsBelowSell(), traded, figures == null ? null : figures.unitsPerDay(),
                cost, result.marginPercent(), marginAt.apply(lowest), marginAt.apply(traded));
    }

    /** The invented copies the item is built from: its own first, then its invented parts'. */
    private List<AnalysisBreakdownV1.Invented> invented(ItemResult result) {
        var invented = new ArrayList<AnalysisBreakdownV1.Invented>();
        if (result.invented() != null) {
            invented.add(invented(result.type(), result.invented(), result.runs()));
        }
        result.inventedParts().forEach(part -> invented.add(invented(part.part(), part.copy(), part.runs())));
        return invented;
    }

    private AnalysisBreakdownV1.Invented invented(TypeId type, com.eveassist.industry.internal.costing.domain.InventedCopy copy, long runs) {
        var source = sde.recipeOfBlueprint(copy.source()).orElseThrow().product();
        var decryptor = copy.decryptor() == null ? null : copy.decryptor().type();
        return new AnalysisBreakdownV1.Invented(type.value(), name(type), source.value(), name(source),
                decryptor == null ? null : decryptor.value(), decryptor == null ? null : name(decryptor), copy.chance(),
                copy.runs(), copy.me(), copy.te(), copy.attemptsFor(runs), copy.datacores(), copy.decryptorCost(),
                copy.techOneCopy(), copy.techOneCopyBought(), copy.copying() == null ? null : copy.copying().total(),
                copy.invention().total(), copy.perRun(), copy.secondsPerAttempt());
    }

    /** Whether the price is 1.3 times what the item has traded at, or more (agreed with the developer, 2026-11-26). */
    private static boolean aboveTraded(BigDecimal price, HistoryFigures figures) {
        return price != null && figures != null && figures.averagePrice() != null
                && price.compareTo(figures.averagePrice().multiply(WARN_AT)) >= 0;
    }

    private String name(TypeId type) {
        return sde.itemType(type).map(item -> item.name()).orElse("#" + type.value());
    }
}
