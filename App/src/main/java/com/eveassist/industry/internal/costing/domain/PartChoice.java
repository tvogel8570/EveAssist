package com.eveassist.industry.internal.costing.domain;

import com.eveassist.sde.Recipe;
import com.eveassist.sde.TypeId;
import java.math.BigDecimal;
import java.math.MathContext;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashSet;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.function.Function;

/**
 * Chooses which parts of a product are built and which are bought. A part can be built when it has a recipe and
 * {@code terms} gives how: with no terms it is always bought.
 *
 * <p><b>Cheapest</b> is an estimate (agreed with the developer on 2026-11-27): a part's unit cost is its materials, each
 * at its cheapest, its job's install cost and what its blueprint costs a run, worked out for a job of
 * {@value #BATCH_RUNS} runs, and compared with its price. Hauling and the builder's time are not compared. Rounding at the real number of runs can differ. A part with no
 * price is built. A part with a price is bought when what it is built from cannot be priced. A recipe that leads back to
 * itself buys that part. Each part's choice is worked out once, so one instance serves all the products of an analysis.
 */
public final class PartChoice {

    static final int BATCH_RUNS = 100;
    private static final MathContext PRECISION = MathContext.DECIMAL64;

    /** How a part is built: its job's terms and what its blueprint costs for each run, 0 where that is not counted. */
    public record Build(JobTerms terms, BigDecimal blueprintCostPerRun) {

        public static Build of(JobTerms terms) {
            return new Build(terms, BigDecimal.ZERO);
        }
    }

    /** What was chosen for the parts below one product. */
    public record Parts(Set<TypeId> bought, Set<TypeId> built) {

        public Parts {
            bought = Set.copyOf(bought);
            built = Set.copyOf(built);
        }
    }

    /** A part's estimated unit cost, null when nothing gives one, and whether building it was chosen. */
    private record Choice(BigDecimal unitCost, boolean build) {
    }

    private final Function<TypeId, Optional<Recipe>> recipes;
    private final Function<TypeId, Optional<BigDecimal>> prices;
    private final Function<TypeId, Optional<BigDecimal>> adjustedPrices;
    private final Function<TypeId, Optional<Build>> terms;
    private final Map<TypeId, Choice> choices = new HashMap<>();
    private final Set<TypeId> open = new HashSet<>();

    public PartChoice(
            Function<TypeId, Optional<Recipe>> recipes, Function<TypeId, Optional<BigDecimal>> prices,
            Function<TypeId, Optional<BigDecimal>> adjustedPrices, Function<TypeId, Optional<Build>> terms) {
        this.recipes = recipes;
        this.prices = prices;
        this.adjustedPrices = adjustedPrices;
        this.terms = terms;
    }

    /** The choice for every part reached from the product's materials, going down through the parts that are built. */
    public Parts partsOf(TypeId product, PartsMode mode) {
        var bought = new LinkedHashSet<TypeId>();
        var built = new LinkedHashSet<TypeId>();
        recipes.apply(product).ifPresent(recipe -> below(product, recipe, mode, bought, built));
        return new Parts(bought, built);
    }

    private void below(TypeId product, Recipe recipe, PartsMode mode, Set<TypeId> bought, Set<TypeId> built) {
        for (var material : recipe.materials()) {
            var part = material.material();
            var partRecipe = recipes.apply(part);
            if (partRecipe.isEmpty() || part.equals(product) || bought.contains(part) || built.contains(part)) {
                continue;
            }
            var build = switch (mode) {
                case BUY -> false;
                case BUILD -> terms.apply(part).isPresent();
                case CHEAPEST -> choice(part).build();
            };
            if (build) {
                built.add(part);
                below(product, partRecipe.get(), mode, bought, built);
            } else {
                bought.add(part);
            }
        }
    }

    private Choice choice(TypeId type) {
        var known = choices.get(type);
        if (known != null) {
            return known;
        }
        var price = prices.apply(type).orElse(null);
        var recipe = recipes.apply(type);
        var how = recipe.isPresent() ? terms.apply(type) : Optional.<Build>empty();
        // a recipe that comes back to a part still being worked out buys it, and that answer is not kept
        if (how.isEmpty() || !open.add(type)) {
            var buy = new Choice(price, false);
            if (how.isEmpty()) {
                choices.put(type, buy);
            }
            return buy;
        }
        var made = unitCostOfBuilding(recipe.get(), how.get());
        open.remove(type);
        var build = price == null || made != null && made.compareTo(price) < 0;
        var result = new Choice(build ? made : price, build);
        choices.put(type, result);
        return result;
    }

    /** Null when a material has no unit cost. */
    private BigDecimal unitCostOfBuilding(Recipe recipe, Build how) {
        var job = JobCosting.cost(recipe, BATCH_RUNS, how.terms(), adjustedPrices);
        var total = job.installCost().add(how.blueprintCostPerRun().multiply(BigDecimal.valueOf(BATCH_RUNS)));
        for (var material : job.materials()) {
            var unit = choice(material.material()).unitCost();
            if (unit == null) {
                return null;
            }
            total = total.add(unit.multiply(BigDecimal.valueOf(material.quantity())));
        }
        return total.divide(BigDecimal.valueOf(job.unitsMade()), PRECISION);
    }
}
