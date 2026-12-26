package com.eveassist.planetary.internal.application;

import com.eveassist.identity.Viewer;
import com.eveassist.market.MarketHistoryService;
import com.eveassist.market.MonthlyPrice;
import com.eveassist.planetary.internal.domain.ColonyAllocation;
import com.eveassist.planetary.internal.domain.ColonyLimit;
import com.eveassist.planetary.internal.domain.ColonyOption;
import com.eveassist.planetary.internal.domain.NetValue;
import com.eveassist.planetary.internal.domain.PilotRota;
import com.eveassist.planetary.internal.domain.ProductTree;
import com.eveassist.sde.ItemType;
import com.eveassist.sde.PlanetType;
import com.eveassist.sde.SdeService;
import com.eveassist.sde.TypeId;
import java.math.BigDecimal;
import java.math.MathContext;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.TreeMap;
import java.util.function.Function;
import java.util.stream.Collectors;
import org.springframework.stereotype.Service;

/**
 * Plans a system's planets with colonies that make a P2 from two raw resources of the same planet. It reads public data
 * only and stores nothing.
 */
@Service
public class SystemPlanner {

    /** The days the ISK figures are for. */
    public static final int DAYS = 30;

    private static final int ALLOCATED_TIER = 2;
    private static final BigDecimal HOURS_PER_DAY = BigDecimal.valueOf(24);

    private final SdeService sde;
    private final MarketHistoryService history;

    SystemPlanner(SdeService sde, MarketHistoryService history) {
        this.sde = sde;
        this.history = history;
    }

    /** Empty when the system is not one of the SDE's. */
    public Optional<SystemPlan> plan(Viewer viewer, PlanRequest request) {
        return sde.solarSystem(request.systemId()).map(system -> plan(system.name(), request));
    }

    private SystemPlan plan(String system, PlanRequest request) {
        var commodities = sde.planetaryCommodities();
        var tree = new ProductTree(sde.planetarySchematics(), commodities);
        var p1CustomsValue = ProductRanking.p1CustomsValue(commodities);
        var products = sde.planetaryProducts();
        var months = history.months(products, ProductRanking.MONTHS);
        var types = sde.planetTypes().stream().collect(Collectors.toMap(PlanetType::id, Function.identity()));
        var planets = sde.planetsOf(request.systemId());
        var available = new HashSet<TypeId>();
        planets.stream().map(planet -> types.get(planet.type())).filter(type -> type != null)
                .forEach(type -> available.addAll(type.resources()));

        // the net per P1 of each month, for the products that have one
        var monthly = new HashMap<TypeId, Map<LocalDate, BigDecimal>>();
        var mean = new HashMap<TypeId, BigDecimal>();
        var factoryProducts = new ArrayList<SystemPlan.FactoryProduct>();
        for (var product : products) {
            var raws = tree.rawResources(product);
            boolean factory = sde.planetTypes().stream().noneMatch(type -> type.resources().containsAll(raws));
            var values = new TreeMap<LocalDate, BigDecimal>();
            for (MonthlyPrice month : months.getOrDefault(product, List.of())) {
                values.put(month.month(), NetValue.perP1(month.averagePrice(), tree.commodity(product).customsValue(),
                        tree.p1Units(product), p1CustomsValue, factory, request.fees()));
            }
            if (values.isEmpty()) {
                continue;
            }
            monthly.put(product, values);
            mean.put(product, values.values().stream().reduce(BigDecimal.ZERO, BigDecimal::add)
                    .divide(BigDecimal.valueOf(values.size()), MathContext.DECIMAL64));
            if (factory && available.containsAll(raws)) {
                factoryProducts.add(new SystemPlan.FactoryProduct(name(product), mean.get(product)));
            }
        }
        factoryProducts.sort(Comparator.comparing(SystemPlan.FactoryProduct::netPerP1).reversed()
                .thenComparing(SystemPlan.FactoryProduct::product));

        var units = request.unitsPerHour().multiply(HOURS_PER_DAY).multiply(BigDecimal.valueOf(DAYS));
        // what a colony's month is worth for one ISK of net per P1
        Function<TypeId, BigDecimal> scale = product -> tree.p1Units(product).multiply(units);
        var sites = planets.stream().map(planet -> {
            var type = types.get(planet.type());
            var options = new ArrayList<ColonyOption>();
            if (type != null) {
                mean.forEach((product, value) -> {
                    // a colony that would lose money is not offered
                    if (tree.commodity(product).tier() == ALLOCATED_TIER && value.signum() > 0
                            && type.resources().containsAll(tree.rawResources(product))) {
                        options.add(new ColonyOption(product, name(product), tree.rawResources(product),
                                value.multiply(scale.apply(product))));
                    }
                });
                options.sort(Comparator.comparing(ColonyOption::name));
            }
            return new ColonyAllocation.Site(planet.name(), options);
        }).toList();

        var colonies = ColonyAllocation.allocate(sites, request.pilots(), request.planetsPerPilot(), request.limit());
        var unlimited = ColonyAllocation.allocate(sites, request.pilots(), request.planetsPerPilot(),
                ColonyLimit.UNLIMITED);
        var pilotCount = BigDecimal.valueOf(request.pilots());

        var planetPlans = planets.stream().map(planet -> {
            var type = types.get(planet.type());
            var lines = new LinkedHashMap<ColonyOption, Integer>();
            colonies.stream().filter(colony -> colony.planet().equals(planet.name()))
                    .forEach(colony -> lines.merge(colony.option(), 1, Integer::sum));
            return new SystemPlan.PlanetPlan(planet.name(), type == null ? null : ProductRanking.kind(type.name()),
                    lines.entrySet().stream().map(line -> new SystemPlan.ColonyLine(line.getKey().name(),
                            line.getValue(), line.getKey().value().multiply(BigDecimal.valueOf(line.getValue()))))
                            .toList());
        }).toList();

        var rota = PilotRota.deal(colonies, request.pilots());
        var pilotPlans = new ArrayList<SystemPlan.PilotPlan>();
        for (int i = 0; i < rota.size(); i++) {
            pilotPlans.add(new SystemPlan.PilotPlan(i + 1,
                    rota.get(i).stream().map(colony -> new SystemPlan.PilotColony(colony.planet(), colony.option().name()))
                            .toList(),
                    worth(rota.get(i))));
        }

        var counts = new TreeMap<String, Integer>();
        var byName = new HashMap<String, TypeId>();
        colonies.forEach(colony -> {
            counts.merge(colony.option().name(), 1, Integer::sum);
            byName.put(colony.option().name(), colony.option().product());
        });
        var figures = history.figures(byName.values());
        var productLines = counts.entrySet().stream().map(entry -> {
            var perDay = request.unitsPerHour().multiply(HOURS_PER_DAY).multiply(BigDecimal.valueOf(entry.getValue()));
            var traded = figures.get(byName.get(entry.getKey()));
            var share = traded == null || traded.unitsPerDay().signum() == 0 ? null
                    : perDay.movePointRight(2).divide(traded.unitsPerDay(), MathContext.DECIMAL64);
            return new SystemPlan.ProductLine(entry.getKey(), entry.getValue(), perDay, share);
        }).sorted(Comparator.comparing(SystemPlan.ProductLine::colonies).reversed()
                .thenComparing(SystemPlan.ProductLine::product)).toList();

        // the plan's total in each month that every product of it traded in
        var totals = new TreeMap<LocalDate, BigDecimal>();
        if (!colonies.isEmpty()) {
            var shared = new HashSet<>(monthly.get(colonies.getFirst().option().product()).keySet());
            colonies.forEach(colony -> shared.retainAll(monthly.get(colony.option().product()).keySet()));
            shared.forEach(month -> totals.put(month, colonies.stream()
                    .map(colony -> monthly.get(colony.option().product()).get(month)
                            .multiply(scale.apply(colony.option().product())))
                    .reduce(BigDecimal.ZERO, BigDecimal::add)
                    .divide(pilotCount, MathContext.DECIMAL64)));
        }
        var pilotPay = pilotPlans.stream().map(SystemPlan.PilotPlan::isk).toList();

        return new SystemPlan(system, planetPlans, pilotPlans, colonies.size(),
                request.pilots() * request.planetsPerPilot(),
                colonies.isEmpty() ? null : worth(colonies).divide(pilotCount, MathContext.DECIMAL64),
                totals.values().stream().min(BigDecimal::compareTo).orElse(null),
                totals.values().stream().max(BigDecimal::compareTo).orElse(null),
                pilotPay.stream().min(BigDecimal::compareTo).orElseThrow(),
                pilotPay.stream().max(BigDecimal::compareTo).orElseThrow(),
                worth(unlimited).divide(pilotCount, MathContext.DECIMAL64), productLines,
                sharedResources(colonies, request.limit()), factoryProducts, !monthly.isEmpty());
    }

    private static BigDecimal worth(List<ColonyAllocation.Colony> colonies) {
        return colonies.stream().map(colony -> colony.option().value()).reduce(BigDecimal.ZERO, BigDecimal::add);
    }

    /** Only the per-product limit lets different products crowd one resource. */
    private List<SystemPlan.SharedResource> sharedResources(List<ColonyAllocation.Colony> colonies, ColonyLimit limit) {
        if (limit.rule() != ColonyLimit.Rule.PER_PRODUCT) {
            return List.of();
        }
        var used = new LinkedHashMap<String, Map<TypeId, Integer>>();
        colonies.forEach(colony -> colony.option().resources().forEach(resource -> used
                .computeIfAbsent(colony.planet(), planet -> new TreeMap<>(Comparator.comparingInt(TypeId::value)))
                .merge(resource, 1, Integer::sum)));
        var result = new ArrayList<SystemPlan.SharedResource>();
        used.forEach((planet, of) -> of.forEach((resource, count) -> {
            if (count > limit.max()) {
                result.add(new SystemPlan.SharedResource(planet, name(resource), count));
            }
        }));
        return result;
    }

    private String name(TypeId type) {
        return sde.itemType(type).map(ItemType::name).orElse("#" + type.value());
    }
}
