package com.eveassist.industry.internal.plan.application;

import com.eveassist.identity.ReadsNoAccountData;
import com.eveassist.industry.internal.costing.application.InventionInputs;
import com.eveassist.industry.internal.costing.domain.Costing;
import com.eveassist.industry.internal.costing.domain.InventedBuilds;
import com.eveassist.industry.internal.costing.domain.InventedWay;
import com.eveassist.industry.internal.costing.domain.InventionCosting;
import com.eveassist.industry.internal.costing.domain.PlanInventions;
import java.math.BigDecimal;
import java.util.HashMap;
import java.util.function.Function;
import com.eveassist.industry.internal.costing.domain.LineCost;
import com.eveassist.industry.internal.plan.domain.Plan;
import com.eveassist.industry.internal.costing.domain.PlanCost;
import com.eveassist.industry.internal.costing.domain.PlanPrice;
import com.eveassist.industry.internal.costing.domain.PlanProduct;
import com.eveassist.sde.SdeService;
import com.eveassist.sde.TypeId;
import java.time.Instant;
import java.util.Comparator;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.stream.Collectors;
import org.springframework.stereotype.Component;

/** Gathers what costing needs, once, so that an edit costs twice with the same inputs. Prices come from the plan. */
@Component
@ReadsNoAccountData
public class PlanCostings {

    private final SdeService sde;
    private final InventionInputs inventions;

    PlanCostings(SdeService sde, InventionInputs inventions) {
        this.sde = sde;
        this.inventions = inventions;
    }

    /**
     * Everything the products could need, bought or built, because an edit can change which, and what inventing the invented
     * among them takes: datacores, decryptors and the Tech I copies priced from contracts. The plan keeps a price for each, so
     * that buying or building a part never needs a new one.
     */
    public Set<TypeId> requiredTypes(List<PlanProduct> products) {
        var types = new java.util.HashSet<TypeId>();
        new Costing(sde::recipeFor, type -> Optional.empty()).cost(products).lines().forEach(line -> types.add(line.type()));
        types.addAll(inventions.typesFor(types));
        return Set.copyOf(types);
    }

    /** Costs with the prices the plan holds now, and never with anything fresher. */
    public Inputs inputs(Plan plan) {
        var prices = plan.prices();
        Function<TypeId, Optional<BigDecimal>> sell = type -> Optional.ofNullable(prices.get(type)).map(PlanPrice::sell);
        return new Inputs(new Costing(sde::recipeFor, sell), prices, inventedWays(sell));
    }

    /**
     * The ways each item whose blueprint is invented can be built in a plan (decision P1): from the copies of every decryptor and
     * none that the plan's prices cover, with skills at V, no research facility and so no fees. A Tech I copy no NPC sells is
     * bought at the plan's contract price a run, and one whose original NPCs sell costs nothing. When no copy is priced, the
     * copy without a decryptor, so that its unpriced datacores are listed to buy; when no Tech I copy can be had at all, none,
     * and the item is built as any other.
     */
    private Function<TypeId, List<InventedWay>> inventedWays(Function<TypeId, Optional<BigDecimal>> sell) {
        Function<TypeId, Optional<InventionCosting.TechOneCopy>> techOneCopies = blueprint -> inventions.pricedFromContracts(blueprint)
                ? sell.apply(blueprint).map(InventionCosting.TechOneCopy.Bought::new)
                : Optional.of(new InventionCosting.TechOneCopy.Copied());
        var builds = new InventedBuilds(sde::inventionOf, sde.decryptors(), sde::recipeOfBlueprint,
                new InventionCosting(sde::recipeOfBlueprint, sell, type -> Optional.empty(), techOneCopies), null,
                InventionCosting.Skills.ALL_FIVE);
        var known = new HashMap<TypeId, List<InventedWay>>();
        return type -> known.computeIfAbsent(type, item -> {
            if (!inventions.invented(item)) {
                return List.of();
            }
            var recipe = sde.inventionOf(item).orElseThrow();
            var invention = builds.of(item);
            var copies = invention.usable().isEmpty() ? invention.options().stream().limit(1).toList() : invention.usable();
            return copies.stream().map(copy -> InventedWay.of(recipe, copy)).toList();
        });
    }

    /** A plan's products have their own table, so the part and material lists leave them out. */
    public PlanDetails details(Plan plan, long version, Inputs inputs) {
        return details(plan, version, inputs, inputs.cost(plan));
    }

    /** For a caller that has already costed the plan, so that it is not costed twice. */
    public PlanDetails details(Plan plan, long version, Inputs inputs, PlanCost cost) {
        var lines = cost.lines().stream()
                .filter(line -> !plan.hasProduct(line.type()))
                .map(this::describe)
                .toList();
        return new PlanDetails(plan.id(), plan.name(), version,
                plan.products().stream().map(this::describe).sorted(Comparator.comparing(PlanProductLine::name)).toList(),
                lines.stream().filter(line -> !line.buildable())
                        .sorted(Comparator.comparing(PlanLineCosting::cost,
                                Comparator.nullsFirst(Comparator.reverseOrder()))
                                .thenComparing(PlanLineCosting::name)).toList(),
                lines.stream().filter(PlanLineCosting::buildable)
                        .sorted(Comparator.comparing(PlanLineCosting::name)).toList(),
                runs(plan, cost),
                cost.total(), cost.inventionCredit(), cost.unpricedLines(), pricesAsOf(cost, inputs), sde.version(), plan.archived());
    }

    /** Everything the plan builds, the products first, each with the runs of its blueprint. */
    List<PlanRunLine> runs(Plan plan, PlanCost cost) {
        return cost.lines().stream().filter(LineCost::built)
                .map(line -> {
                    var invention = line.invention();
                    return new PlanRunLine(line.type().value(), name(line.type()), plan.hasProduct(line.type()),
                            line.quantity(), line.runs(), line.unitsMade(), line.seconds(), invention != null,
                            invention == null || invention.decryptor() == null ? null : name(invention.decryptor()),
                            invention == null ? 0 : invention.attempts(), invention == null ? 0 : invention.copies());
                })
                .sorted(Comparator.comparing(PlanRunLine::product).reversed().thenComparing(PlanRunLine::name))
                .toList();
    }

    PlanLineCosting describe(LineCost line) {
        var type = sde.itemType(line.type());
        return new PlanLineCosting(line.type().value(),
                type.map(item -> item.name()).orElse("#" + line.type().value()),
                type.map(item -> item.groupName()).orElse(""),
                line.quantity(), line.buildable(), line.built(), line.unitPrice(), line.cost());
    }

    PlanProductLine describe(PlanProduct product) {
        return new PlanProductLine(product.type().value(), name(product.type()), product.quantity());
    }

    public String name(TypeId type) {
        return sde.itemType(type).map(item -> item.name()).orElse("#" + type.value());
    }

    PlanTotal total(PlanCost cost, Inputs inputs) {
        return new PlanTotal(cost.total(), sde.version(), pricesAsOf(cost, inputs));
    }

    /** The oldest price among the items that are bought, which is when the quote's prices were last taken. */
    Instant pricesAsOf(PlanCost cost, Inputs inputs) {
        return cost.lines().stream().filter(line -> !line.built())
                .map(line -> inputs.prices().get(line.type())).filter(java.util.Objects::nonNull)
                .map(PlanPrice::asOf).min(Instant::compareTo).orElse(null);
    }

    /** Only an item with a blueprint can be a product. */
    public boolean isBuildable(TypeId type) {
        return sde.recipeFor(type).isPresent();
    }

    String sdeVersion() {
        return sde.version();
    }

    record Inputs(Costing costing, Map<TypeId, PlanPrice> prices, Function<TypeId, List<InventedWay>> ways) {

        PlanCost cost(Plan plan) {
            var chosen = PlanInventions.choose(costing, plan.products(), plan.boughtParts(), ways);
            return costing.cost(plan.products(), plan.boughtParts(), chosen);
        }
    }
}
