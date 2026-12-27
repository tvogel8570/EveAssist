package com.eveassist.planetary.internal.application;

import com.eveassist.identity.Viewer;
import com.eveassist.market.MarketHistoryService;
import com.eveassist.market.MonthlyPrice;
import com.eveassist.planetary.internal.domain.ColonyAllocation;
import com.eveassist.planetary.internal.domain.ColonyLimit;
import com.eveassist.planetary.internal.domain.ColonyOption;
import com.eveassist.planetary.internal.domain.NetValue;
import com.eveassist.planetary.internal.domain.PilotRota;
import com.eveassist.planetary.internal.domain.PriceRisk;
import com.eveassist.planetary.internal.domain.ProductTree;
import com.eveassist.planetary.internal.domain.Steadiness;
import com.eveassist.planetary.internal.domain.Trend;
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
import java.util.TreeSet;
import java.util.function.Function;
import java.util.stream.Collectors;
import org.springframework.stereotype.Service;

/**
 * Plans a system's planets with colonies that make a P2 from raw resources of the same planet. It reads public
 * data only and stores nothing.
 */
@Service
public class SystemPlanner {

    /** The days the ISK figures are for. */
    public static final int DAYS = 30;

    private static final BigDecimal P1_PER_P2 = BigDecimal.valueOf(16);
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
            boolean factory = sde.planetTypes().stream()
                    .noneMatch(type -> tree.madeOnOnePlanet(product, type.resources()));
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
                factoryProducts.add(new SystemPlan.FactoryProduct(name(product), tree.commodity(product).tier(),
                        mean.get(product)));
            }
        }
        factoryProducts.sort(Comparator.comparing(SystemPlan.FactoryProduct::netPerP1).reversed()
                .thenComparing(SystemPlan.FactoryProduct::product));

        // every colony is taken to extract the same, whatever it makes of it, counted here in P1 units
        var p1PerDay = request.unitsPerHour().multiply(P1_PER_P2).multiply(HOURS_PER_DAY);
        var p1InPeriod = p1PerDay.multiply(BigDecimal.valueOf(DAYS));
        var leftOut = new TreeSet<String>();
        var sites = planets.stream().map(planet -> {
            var type = types.get(planet.type());
            var options = new ArrayList<ColonyOption>();
            if (type != null) {
                mean.forEach((product, value) -> {
                    // a colony that would lose money is not offered
                    if (tree.commodity(product).tier() == 2 && value.signum() > 0
                            && !request.excluded().contains(product)
                            && tree.madeOnOnePlanet(product, type.resources())) {
                        var swing = Steadiness.of(List.copyOf(monthly.get(product).values())).orElseThrow()
                                .swingPercent();
                        if (request.leaveOutJumpy() && PriceRisk.jumpy(swing)) {
                            leftOut.add(name(product));
                        } else {
                            options.add(new ColonyOption(product, name(product), tree.rawResources(product),
                                    value.multiply(p1InPeriod)));
                        }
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
        var days = history.recentDays(byName.values(), 2 * Trend.WINDOW_DAYS);
        var planWorth = worth(colonies);
        var stressed = BigDecimal.ZERO;
        var risks = new HashMap<TypeId, PriceRisk>();
        var shareOfIsk = new HashMap<TypeId, BigDecimal>();
        for (var product : byName.values()) {
            var values = monthly.get(product);
            var steadiness = Steadiness.of(List.copyOf(values.values())).orElseThrow();
            boolean factory = false; // only colonies that need no factory are allocated
            var trend = Trend.of(days.getOrDefault(product, List.of()).stream()
                    .map(day -> new Trend.Day(day.daysBack(), day.averagePrice(), day.volume())).toList(),
                    price -> NetValue.perP1(price, tree.commodity(product).customsValue(), tree.p1Units(product),
                            p1CustomsValue, factory, request.fees()));
            risks.put(product, PriceRisk.of(steadiness, trend));
            var mine = colonies.stream().filter(colony -> colony.option().product().equals(product)).toList();
            shareOfIsk.put(product, worth(mine).movePointRight(2).divide(planWorth, MathContext.DECIMAL64));
            stressed = stressed.add(steadiness.worst().multiply(p1InPeriod)
                    .multiply(BigDecimal.valueOf(mine.size())));
        }
        var productLines = counts.entrySet().stream().map(entry -> {
            var perDay = p1PerDay.multiply(BigDecimal.valueOf(entry.getValue()))
                    .divide(tree.p1Units(byName.get(entry.getKey())), MathContext.DECIMAL64);
            var traded = figures.get(byName.get(entry.getKey()));
            var share = traded == null || traded.unitsPerDay().signum() == 0 ? null
                    : perDay.movePointRight(2).divide(traded.unitsPerDay(), MathContext.DECIMAL64);
            var product = byName.get(entry.getKey());
            return new SystemPlan.ProductLine(product, entry.getKey(), entry.getValue(), perDay, share, shareOfIsk.get(product),
                    risks.get(product));
        }).sorted(Comparator.comparing(SystemPlan.ProductLine::iskSharePercent).reversed()
                .thenComparing(SystemPlan.ProductLine::product)).toList();

        // the plan's total in each month that every product of it traded in
        var totals = new TreeMap<LocalDate, BigDecimal>();
        if (!colonies.isEmpty()) {
            var shared = new HashSet<>(monthly.get(colonies.getFirst().option().product()).keySet());
            colonies.forEach(colony -> shared.retainAll(monthly.get(colony.option().product()).keySet()));
            shared.forEach(month -> totals.put(month, colonies.stream()
                    .map(colony -> monthly.get(colony.option().product()).get(month).multiply(p1InPeriod))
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
                worth(unlimited).divide(pilotCount, MathContext.DECIMAL64),
                colonies.isEmpty() ? null : stressed.divide(pilotCount, MathContext.DECIMAL64), productLines,
                sharedResources(colonies, request.limit()), factoryProducts, List.copyOf(leftOut),
                request.excluded().stream().filter(products::contains)
                        .map(type -> new SystemPlan.Excluded(type, name(type)))
                        .sorted(Comparator.comparing(SystemPlan.Excluded::product)).toList(),
                !monthly.isEmpty());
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
