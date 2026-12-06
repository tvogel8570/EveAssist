package com.eveassist.industry.internal.costing.domain;

import com.eveassist.sde.Recipe;
import com.eveassist.sde.RecipeMaterial;
import com.eveassist.sde.TypeId;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.function.Function;

/**
 * Works out what a plan needs. Anything with a blueprint is built unless the plan buys it, and everything else is
 * bought. Every blueprint is taken at {@link #ME} and {@link #TE}, with no skills, facilities, taxes or surplus credit
 * yet. Demand for an item is added up across the plan before its runs are rounded up, so shared intermediates are
 * built together. An item given an {@link InventedWay} is built from invented copies instead: at the copy's ME and TE, one
 * job per copy, and its attempts' datacores, decryptors and Tech I copies are bought with the rest.
 */
public final class Costing {

    /** The material efficiency a plan assumes for every blueprint, in percent. */
    public static final int ME = 10;
    /** The time efficiency a plan assumes for every blueprint, in percent. */
    public static final int TE = 20;

    private final Function<TypeId, Optional<Recipe>> recipes;
    private final Function<TypeId, Optional<BigDecimal>> prices;

    public Costing(Function<TypeId, Optional<Recipe>> recipes, Function<TypeId, Optional<BigDecimal>> prices) {
        this.recipes = recipes;
        this.prices = prices;
    }

    public PlanCost cost(List<PlanProduct> products) {
        return cost(products, Set.of());
    }

    /** A product is always built, even if it is also a part that the plan buys elsewhere. */
    public PlanCost cost(List<PlanProduct> products, Set<TypeId> boughtParts) {
        return cost(products, boughtParts, Map.of());
    }

    /**
     * @param ways how each item built from invented copies is invented; an item without one, or one that is bought, is built
     *        as any other
     */
    public PlanCost cost(List<PlanProduct> products, Set<TypeId> boughtParts, Map<TypeId, InventedWay> ways) {
        var bought = new HashSet<>(boughtParts);
        products.forEach(product -> bought.remove(product.type()));
        Map<TypeId, Long> demand = new LinkedHashMap<>();
        products.forEach(product -> demand.merge(product.type(), product.quantity(), Long::sum));
        List<LineCost> lines = new ArrayList<>();
        var total = BigDecimal.ZERO;
        var credit = BigDecimal.ZERO;
        int unpriced = 0;
        for (TypeId type : parentsFirst(products, bought, ways)) {
            long quantity = demand.get(type);
            var recipe = recipes.apply(type);
            if (recipe.isPresent() && !bought.contains(type)) {
                long runs = Math.ceilDiv(quantity, recipe.get().unitsPerRun());
                var way = ways.get(type);
                var terms = way == null ? JobTerms.PLAN : way.terms();
                // one job for all runs, or one for each copy's runs, the last taking what is left
                long jobRuns = way == null ? runs : way.copy().runs();
                long fullJobs = runs / jobRuns;
                long lastJob = runs % jobRuns;
                for (RecipeMaterial material : recipe.get().materials()) {
                    long needed = Math.multiplyExact(fullJobs, JobCosting.materialQuantity(material.quantity(), jobRuns, terms))
                            + (lastJob == 0 ? 0 : JobCosting.materialQuantity(material.quantity(), lastJob, terms));
                    demand.merge(material.material(), needed, Long::sum);
                }
                long seconds = Math.multiplyExact(fullJobs, JobCosting.seconds(recipe.get().secondsPerRun(), jobRuns, terms))
                        + (lastJob == 0 ? 0 : JobCosting.seconds(recipe.get().secondsPerRun(), lastJob, terms));
                LineCost.Invention invention = null;
                if (way != null) {
                    long attempts = way.attempts(runs);
                    for (RecipeMaterial used : way.perAttempt()) {
                        demand.merge(used.material(), Math.multiplyExact(used.quantity(), attempts), Long::sum);
                    }
                    invention = new LineCost.Invention(way.decryptor(), attempts, way.copies(runs));
                    credit = credit.add(unusedRuns(way, runs, attempts));
                }
                lines.add(new LineCost(type, quantity, true, true, null, null, runs,
                        Math.multiplyExact(runs, recipe.get().unitsPerRun()), seconds, invention));
            } else {
                var price = prices.apply(type);
                var cost = price.map(unit -> unit.multiply(BigDecimal.valueOf(quantity))).orElse(null);
                if (cost == null) {
                    unpriced++;
                } else {
                    total = total.add(cost);
                }
                lines.add(LineCost.bought(type, quantity, recipe.isPresent(), price.orElse(null), cost));
            }
        }
        credit = credit.setScale(2, RoundingMode.HALF_UP);
        return new PlanCost(lines, total.subtract(credit), unpriced, credit);
    }

    /**
     * What the whole attempts bought for an invented item cost beyond the runs the plan builds: the attempts past the expected
     * ones, at what an attempt's inputs cost (item 10 of documentation/architecture/invention-in-plans-and-projects.md, the
     * developer, 2026-12-06). The expected copies' runs beyond those built and the rounding up of the attempts are both in it,
     * as a run is charged an attempt over the runs a success is expected to give, as a project and an analysis charge it.
     * Zero when an input of the attempt has no price: the item's cost is then unknown anyway.
     */
    private BigDecimal unusedRuns(InventedWay way, long runs, long attempts) {
        var attempt = BigDecimal.ZERO;
        for (RecipeMaterial used : way.perAttempt()) {
            var price = prices.apply(used.material());
            if (price.isEmpty()) {
                return BigDecimal.ZERO;
            }
            attempt = attempt.add(price.get().multiply(BigDecimal.valueOf(used.quantity())));
        }
        return BigDecimal.valueOf(attempts).subtract(way.copy().attemptsFor(runs)).multiply(attempt);
    }

    /**
     * Every item's demand is complete by the time it is reached, because all that use it come earlier. What an invented item's
     * attempts use counts as its materials.
     */
    private List<TypeId> parentsFirst(List<PlanProduct> products, Set<TypeId> bought, Map<TypeId, InventedWay> ways) {
        List<TypeId> finished = new ArrayList<>();
        Set<TypeId> seen = new HashSet<>();
        products.forEach(product -> visit(product.type(), bought, ways, seen, finished));
        Collections.reverse(finished);
        return finished;
    }

    private void visit(TypeId type, Set<TypeId> bought, Map<TypeId, InventedWay> ways, Set<TypeId> seen, List<TypeId> finished) {
        if (seen.add(type)) {
            if (!bought.contains(type)) {
                var recipe = recipes.apply(type);
                recipe.ifPresent(found -> found.materials()
                        .forEach(material -> visit(material.material(), bought, ways, seen, finished)));
                var way = ways.get(type);
                if (recipe.isPresent() && way != null) {
                    way.perAttempt().forEach(used -> visit(used.material(), bought, ways, seen, finished));
                }
            }
            finished.add(type);
        }
    }
}
