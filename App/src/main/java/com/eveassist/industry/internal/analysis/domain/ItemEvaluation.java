package com.eveassist.industry.internal.analysis.domain;

import com.eveassist.industry.internal.costing.domain.BuilderTerms;
import com.eveassist.industry.internal.costing.domain.FacilityTerms;
import com.eveassist.industry.internal.costing.domain.InventedCopy;
import com.eveassist.industry.internal.costing.domain.InventionCosting;
import com.eveassist.industry.internal.costing.domain.JobTerms;
import com.eveassist.industry.internal.costing.domain.PartChoice;
import com.eveassist.industry.internal.costing.domain.PlanProduct;
import com.eveassist.industry.internal.costing.domain.ProductSkill;
import com.eveassist.industry.internal.project.costing.domain.ProjectBuild;
import com.eveassist.industry.internal.project.costing.domain.ProjectCost;
import com.eveassist.industry.internal.project.costing.domain.ProjectCosting;
import com.eveassist.industry.internal.project.costing.domain.ProjectDefinition;
import com.eveassist.industry.internal.project.costing.domain.ProjectWarning;
import com.eveassist.industry.internal.project.domain.ProjectSettings;
import com.eveassist.sde.Decryptor;
import com.eveassist.sde.InventionRecipe;
import com.eveassist.sde.ProductKind;
import com.eveassist.sde.Recipe;
import com.eveassist.sde.TimeSkill;
import com.eveassist.sde.TypeId;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.function.Predicate;
import java.util.function.Function;

/**
 * Works out the items of one analysis. A product is costed as a project of that one item is ({@link ProjectCosting}),
 * with no time value and no contract fee, jobs cut at least cost and the blueprint cost of its offer; selling, fees and margin are the
 * analysis's own. It reads nothing: all it needs arrives as {@link Inputs}. Not safe to share between threads.
 */
public final class ItemEvaluation {

    private static final BigDecimal HUNDRED = BigDecimal.valueOf(100);
    private static final int SCALE = 6;

    /**
     * @param materialPrices a unit's price at the settings' material side, for what is bought and for surplus parts
     * @param salePrices a unit's price at the selling basis, before fees
     * @param blueprints how the blueprint of an item with a recipe can be had
     * @param inventions how invented blueprints are made
     */
    public record Inputs(
            Function<TypeId, Optional<Recipe>> recipes, Function<TypeId, Optional<ProductKind>> kinds,
            Function<TypeId, List<TimeSkill>> timeSkills, Function<TypeId, Optional<BigDecimal>> materialPrices,
            Function<TypeId, Optional<BigDecimal>> salePrices, Function<TypeId, Optional<BigDecimal>> adjustedPrices,
            Function<TypeId, Optional<BigDecimal>> volumes, Function<TypeId, BlueprintOffer> blueprints, Inventions inventions) {

        /** With no invention. */
        public Inputs(
                Function<TypeId, Optional<Recipe>> recipes, Function<TypeId, Optional<ProductKind>> kinds,
                Function<TypeId, List<TimeSkill>> timeSkills, Function<TypeId, Optional<BigDecimal>> materialPrices,
                Function<TypeId, Optional<BigDecimal>> salePrices, Function<TypeId, Optional<BigDecimal>> adjustedPrices,
                Function<TypeId, Optional<BigDecimal>> volumes, Function<TypeId, BlueprintOffer> blueprints) {
            this(recipes, kinds, timeSkills, materialPrices, salePrices, adjustedPrices, volumes, blueprints, Inventions.NONE);
        }
    }

    /**
     * What inventing needs. Datacores and decryptors are priced at the material side, with the materials.
     *
     * @param recipes how the blueprint of a Tech II product is invented
     * @param decryptors the decryptors an attempt can use, each tried
     * @param recipesOfBlueprints the manufacturing recipe of a blueprint, for the Tech I product of a source
     * @param techOneCopies how a copy of a Tech I blueprint is had, empty when it cannot be
     */
    public record Inventions(
            Function<TypeId, Optional<InventionRecipe>> recipes, List<Decryptor> decryptors,
            Function<TypeId, Optional<Recipe>> recipesOfBlueprints,
            Function<TypeId, Optional<InventionCosting.TechOneCopy>> techOneCopies) {

        public static final Inventions NONE = new Inventions(type -> Optional.empty(), List.of(), type -> Optional.empty(),
                type -> Optional.empty());

        public Inventions {
            decryptors = List.copyOf(decryptors);
        }
    }

    private final AnalysisSettings settings;
    /** What the facility gives each item's job, or null when none is chosen. */
    private final Function<TypeId, FacilityAnswer> facility;
    private final Inputs inputs;
    /** What the research facility gives copying and invention, or null when none is chosen. */
    private final ResearchAnswers research;
    private final PartChoice parts;
    private final ProjectCosting costing;
    private final InventionCosting invention;

    /** @param facility the chosen facility's terms for every item alike, or empty when none is chosen */
    public ItemEvaluation(AnalysisSettings settings, Optional<FacilityTerms> facility, Inputs inputs) {
        this(settings, facility.<Function<TypeId, FacilityAnswer>>map(terms -> type -> new FacilityAnswer.Terms(terms)).orElse(null),
                inputs);
    }

    /**
     * @param facility what the chosen facility gives each item's manufacturing job, or null when none is chosen. A part the
     *        facility has no terms for is bought, and a product with none has no cost
     */
    public ItemEvaluation(AnalysisSettings settings, Function<TypeId, FacilityAnswer> facility, Inputs inputs) {
        this(settings, facility, null, inputs);
    }

    /**
     * @param research what the research facility gives the copying and invention of invented items, or null when none
     *        is chosen: they then have no install cost, and the item says so
     */
    public ItemEvaluation(AnalysisSettings settings, Function<TypeId, FacilityAnswer> facility, ResearchAnswers research, Inputs inputs) {
        this.settings = settings;
        this.facility = facility;
        this.research = research;
        this.inputs = inputs;
        this.invention = new InventionCosting(inputs.inventions().recipesOfBlueprints(), inputs.materialPrices(),
                inputs.adjustedPrices(), inputs.inventions().techOneCopies());
        this.parts = new PartChoice(inputs.recipes(), inputs.materialPrices(), inputs.adjustedPrices(),
                part -> inputs.kinds().apply(part).filter(ItemRules::buildableAsPart)
                        // a part whose blueprint cannot be bought, or has no price, is itself bought
                        .filter(kind -> offer(part, kind).costKnown())
                        // nor can a part the facility does not build or has no index for
                        .filter(kind -> facility == null || facility.apply(part) instanceof FacilityAnswer.Terms)
                        .map(kind -> new PartChoice.Build(terms(part, kind), offer(part, kind).costPerRun())));
        this.costing = new ProjectCosting(inputs.recipes(), inputs.materialPrices(), inputs.adjustedPrices(), inputs.volumes());
    }

    /** The product must have a recipe and a kind. */
    public ItemResult evaluate(TypeId product) {
        var recipe = inputs.recipes().apply(product).orElseThrow();
        var kind = inputs.kinds().apply(product).orElseThrow();
        int runs = ItemRules.runs(kind);
        long units = Math.multiplyExact((long) runs, recipe.unitsPerRun());
        var chosen = parts.partsOf(product, settings.parts());
        if (kind.invented()) {
            return invented(product, kind, runs, units, chosen);
        }
        return result(product, runs, units, cost(product, units, build(product, kind), chosen), chosen, List.of(), null);
    }

    /** The runs of the product built as given, its parts as chosen. */
    private ProjectCost cost(TypeId product, long units, ProjectBuild productBuild, PartChoice.Parts chosen) {
        Map<TypeId, ProjectBuild> builds = new HashMap<>();
        builds.put(product, productBuild);
        chosen.built().forEach(part -> builds.put(part, build(part, inputs.kinds().apply(part).orElseThrow())));
        return costing.cost(new ProjectDefinition(List.of(new PlanProduct(product, units)), chosen.bought(), builds,
                new ProjectSettings(BigDecimal.ZERO, settings.haulingPerCubicMeter(), BigDecimal.ZERO,
                        ProjectSettings.QuoteMode.MARGIN, BigDecimal.ZERO, BigDecimal.ZERO, BigDecimal.ZERO)));
    }

    /**
     * An invented product, from copies the user invents (requirements, Invention): costed with no decryptor and with each,
     * the lowest delivered cost kept. A job is at most one copy's runs. With no option (no Tech I copy to be had) it is
     * costed as a Tech II blueprint would be and is unobtainable; with no priced option it has no cost and names what has
     * no price. Copying and invention take the research facility's terms; a gap there leaves the item without a cost.
     */
    private ItemResult invented(TypeId product, ProductKind kind, int runs, long units, PartChoice.Parts chosen) {
        var recipe = inputs.inventions().recipes().apply(product).orElseThrow();
        var warnings = new ArrayList<ItemWarning>();
        warnings.add(new ItemWarning(ItemWarning.Kind.INVENTION_ESTIMATED, product));
        var techOne = inputs.inventions().recipesOfBlueprints().apply(recipe.sources().getFirst().blueprint())
                .map(Recipe::product).orElseThrow();
        var copyingTerms = FacilityTerms.NONE;
        var inventionTerms = FacilityTerms.NONE;
        ItemWarning copyingGap = null;
        if (research == null) {
            warnings.add(new ItemWarning(ItemWarning.Kind.NO_RESEARCH_FACILITY, product));
        } else {
            switch (research.invention().apply(product)) {
                case FacilityAnswer.Terms(var terms) -> inventionTerms = terms;
                case FacilityAnswer.MissingIndex ignored -> warnings.add(new ItemWarning(ItemWarning.Kind.INVENTION_MISSING_INDEX, product));
                case FacilityAnswer.NotOffered ignored -> warnings.add(new ItemWarning(ItemWarning.Kind.INVENTION_NOT_OFFERED, product));
            }
            switch (research.copying().apply(techOne)) {
                case FacilityAnswer.Terms(var terms) -> copyingTerms = terms;
                case FacilityAnswer.MissingIndex ignored -> copyingGap = new ItemWarning(ItemWarning.Kind.COPYING_MISSING_INDEX, product);
                case FacilityAnswer.NotOffered ignored -> copyingGap = new ItemWarning(ItemWarning.Kind.COPYING_NOT_OFFERED, product);
            }
        }
        var options = invention.options(recipe, inputs.inventions().decryptors(),
                new InventionCosting.Terms(copyingTerms, inventionTerms, InventionCosting.Skills.ALL_FIVE));
        if (options.isEmpty()) {
            warnings.add(new ItemWarning(ItemWarning.Kind.UNOBTAINABLE_BLUEPRINT, product));
            return result(product, runs, units, cost(product, units, build(product, kind), chosen), chosen, warnings, null);
        }
        var priced = options.stream().filter(InventedCopy::priced).toList();
        if (priced.isEmpty()) {
            // what an attempt with no decryptor lacks, which every option lacks too
            options.getFirst().unpriced().forEach(type -> warnings.add(new ItemWarning(ItemWarning.Kind.UNPRICED_MATERIAL, type)));
            return result(product, runs, units, cost(product, units, build(product, kind), chosen), chosen, warnings, null);
        }
        InventedCopy best = null;
        ProjectCost cheapest = null;
        for (var copy : priced) {
            var cost = cost(product, units, inventedBuild(product, copy), chosen);
            if (cheapest == null || cost.deliveredCost().compareTo(cheapest.deliveredCost()) < 0) {
                best = copy;
                cheapest = cost;
            }
        }
        if (!best.techOneCopyBought() && copyingGap != null) {
            warnings.add(copyingGap);
        }
        if (best.techOneCopyBought()) {
            var techOneOfBest = inputs.inventions().recipesOfBlueprints().apply(best.source()).map(Recipe::product).orElseThrow();
            warnings.add(new ItemWarning(ItemWarning.Kind.CONTRACT_BLUEPRINT, techOneOfBest));
        }
        return result(product, runs, units, cheapest, chosen, warnings, best);
    }

    /** The product built from invented copies: their ME, TE and cost per run, and no job larger than one copy. */
    private ProjectBuild inventedBuild(TypeId product, InventedCopy copy) {
        var typed = terms(product, inputs.kinds().apply(product).orElseThrow());
        return new ProjectBuild.Typed(new JobTerms(copy.me(), copy.te(), typed.facility(), typed.builder()), copy.perRun(),
                com.eveassist.industry.internal.costing.domain.SplitPolicy.LEAST_COST, (long) copy.runs());
    }

    private ItemResult result(TypeId product, int runs, long units, ProjectCost cost, PartChoice.Parts chosen,
            List<ItemWarning> more, InventedCopy invented) {
        var warnings = new LinkedHashSet<ItemWarning>(more);
        for (ProjectWarning warning : cost.warnings()) {
            kindOf(warning.kind()).ifPresent(kind -> warnings.add(new ItemWarning(kind, warning.type())));
        }
        if (facility == null) {
            warnings.add(new ItemWarning(ItemWarning.Kind.NO_FACILITY, product));
        }
        // the product's own blueprint, and those of the parts that are built, and where they are built
        for (var demand : cost.demands()) {
            var type = demand.type();
            if (facility != null) {
                switch (facility.apply(type)) {
                    case FacilityAnswer.MissingIndex ignored -> warnings.add(new ItemWarning(ItemWarning.Kind.MISSING_COST_INDEX, type));
                    case FacilityAnswer.NotOffered ignored -> warnings.add(new ItemWarning(ItemWarning.Kind.NOT_OFFERED, type));
                    case FacilityAnswer.Terms ignored -> {
                    }
                }
            }
            var offer = offer(type, inputs.kinds().apply(type).orElseThrow());
            if (offer.source() == BlueprintOffer.Source.CONTRACT) {
                warnings.add(new ItemWarning(ItemWarning.Kind.CONTRACT_BLUEPRINT, type));
            } else if (offer.source() == BlueprintOffer.Source.EARLIER_CONTRACT) {
                warnings.add(new ItemWarning(ItemWarning.Kind.CONTRACT_BLUEPRINT, type));
                warnings.add(new ItemWarning(ItemWarning.Kind.EARLIER_CONTRACT_PRICE, type));
            } else if (offer.source() == BlueprintOffer.Source.NO_CONTRACT_PRICE) {
                warnings.add(new ItemWarning(ItemWarning.Kind.UNPRICED_BLUEPRINT, type));
            } else if (offer.source() == BlueprintOffer.Source.UNOBTAINABLE) {
                warnings.add(new ItemWarning(ItemWarning.Kind.UNOBTAINABLE_BLUEPRINT, type));
            }
        }
        var sale = inputs.salePrices().apply(product).filter(price -> price.signum() > 0).orElse(null);
        if (sale == null) {
            warnings.add(new ItemWarning(ItemWarning.Kind.NO_SALE_PRICE, product));
        }
        BigDecimal costPerUnit = null;
        BigDecimal profit = null;
        BigDecimal margin = null;
        boolean complete = warnings.stream().map(ItemWarning::kind).noneMatch(LEAVES_NO_COST);
        if (complete) {
            costPerUnit = cost.deliveredCost().divide(BigDecimal.valueOf(units), SCALE, RoundingMode.HALF_UP);
            if (sale != null) {
                var fees = settings.fees();
                var afterFees = sale.multiply(HUNDRED.subtract(fees.percent())).movePointLeft(2);
                // the flat fee is paid once for the batch, so each unit carries its part
                var flatPerUnit = fees.flatFee().divide(BigDecimal.valueOf(units), SCALE, RoundingMode.HALF_UP);
                profit = afterFees.subtract(flatPerUnit).subtract(costPerUnit).setScale(SCALE, RoundingMode.HALF_UP);
                margin = profit.multiply(HUNDRED).divide(sale, SCALE, RoundingMode.HALF_UP);
            }
        }
        return new ItemResult(product, runs, units, sale, costPerUnit, profit, margin, cost.totalSeconds(),
                new ArrayList<>(warnings), cost, chosen, invented);
    }

    /** What leaves an item without a cost: something it needs has no price, or a facility cannot do a job of it. */
    private static final Predicate<ItemWarning.Kind> LEAVES_NO_COST = kind -> switch (kind) {
        case UNPRICED_MATERIAL, UNPRICED_BLUEPRINT, MISSING_COST_INDEX, NOT_OFFERED, COPYING_MISSING_INDEX, COPYING_NOT_OFFERED,
             INVENTION_MISSING_INDEX, INVENTION_NOT_OFFERED -> true;
        default -> false;
    };

    /** What the costing says that an analysis repeats. The rest does not arise or is about quoting. */
    private static Optional<ItemWarning.Kind> kindOf(ProjectWarning.Kind kind) {
        return switch (kind) {
            case UNPRICED_MATERIAL -> Optional.of(ItemWarning.Kind.UNPRICED_MATERIAL);
            case UNPRICED_SURPLUS -> Optional.of(ItemWarning.Kind.UNPRICED_SURPLUS);
            case MISSING_ADJUSTED_PRICE -> Optional.of(ItemWarning.Kind.MISSING_ADJUSTED_PRICE);
            case MISSING_VOLUME -> Optional.of(ItemWarning.Kind.MISSING_VOLUME);
            // the analysis says the facility's gaps itself, from its own answers
            case NO_FACILITY, NO_MARKET_PRICE, TOO_FEW_RUNS, USES_ORIGINAL, TIME_BOUND_NOT_MET, MISSING_COST_INDEX, NOT_OFFERED ->
                    Optional.empty();
        };
    }

    private ProjectBuild build(TypeId type, ProductKind kind) {
        return new ProjectBuild.Typed(terms(type, kind), offer(type, kind).costPerRun());
    }

    /**
     * The rule about blueprints from NPCs and contracts does not look at invented ones, which are copies by nature, or at
     * tier three.
     */
    private BlueprintOffer offer(TypeId type, ProductKind kind) {
        return ItemRules.fromNpcsOrContracts(kind) ? inputs.blueprints().apply(type) : BlueprintOffer.MARKET;
    }

    /** The facility's terms for the item's job; none where no facility is chosen or it gives none. */
    private FacilityTerms facilityTerms(TypeId type) {
        return facility != null && facility.apply(type) instanceof FacilityAnswer.Terms(var terms) ? terms : FacilityTerms.NONE;
    }

    private JobTerms terms(TypeId type, ProductKind kind) {
        var efficiency = ItemRules.efficiency(kind, offer(type, kind));
        var builder = settings.builder();
        var skills = inputs.timeSkills().apply(type).stream()
                .map(skill -> new ProductSkill(builder.level(skill.skill()), skill.percentPerLevel())).toList();
        return new JobTerms(efficiency.me(), efficiency.te(), facilityTerms(type),
                new BuilderTerms(builder.industry(), builder.advancedIndustry(), skills, builder.implantTimePercent()));
    }
}
