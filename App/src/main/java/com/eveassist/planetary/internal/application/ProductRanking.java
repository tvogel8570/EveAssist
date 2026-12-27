package com.eveassist.planetary.internal.application;

import com.eveassist.identity.Viewer;
import com.eveassist.market.DailyPrice;
import com.eveassist.market.HistoryFigures;
import com.eveassist.market.MarketHistoryService;
import com.eveassist.market.MonthlyPrice;
import com.eveassist.planetary.internal.domain.NetValue;
import com.eveassist.planetary.internal.domain.PlanetaryFees;
import com.eveassist.planetary.internal.domain.ProductTree;
import com.eveassist.planetary.internal.domain.Steadiness;
import com.eveassist.planetary.internal.domain.Trend;
import com.eveassist.sde.ItemType;
import com.eveassist.sde.PlanetType;
import com.eveassist.sde.PlanetaryCommodity;
import com.eveassist.sde.SdeService;
import com.eveassist.sde.TypeId;
import java.math.BigDecimal;
import java.util.Comparator;
import java.util.List;
import java.util.Map;
import java.util.function.UnaryOperator;
import org.springframework.stereotype.Service;

/** Ranks the planetary products by what they leave after fees and tax. Public data, the same for every viewer. */
@Service
public class ProductRanking {

    /** The finished months the figures are worked out over. */
    public static final int MONTHS = 12;

    private final SdeService sde;
    private final MarketHistoryService history;

    ProductRanking(SdeService sde, MarketHistoryService history) {
        this.sde = sde;
        this.history = history;
    }

    /**
     * Every product, the most valuable per P1 first; those with no figures last, by name. A P1 or P2 is taken to be
     * made on one planet when a kind of planet has all its raw resources. Everything else, and every P3 and P4, goes
     * through a factory planet.
     */
    public List<RankedProduct> rank(Viewer viewer, PlanetaryFees fees) {
        var commodities = sde.planetaryCommodities();
        var tree = new ProductTree(sde.planetarySchematics(), commodities);
        var p1CustomsValue = p1CustomsValue(commodities);
        var products = sde.planetaryProducts();
        var months = history.months(products, MONTHS);
        var figures = history.figures(products);
        var days = history.recentDays(products, 2 * Trend.WINDOW_DAYS);
        var planetTypes = sde.planetTypes();
        return products.stream()
                .map(product -> ranked(product, tree, p1CustomsValue, fees, planetTypes, months, figures, days))
                .sorted(Comparator
                        .comparing((RankedProduct product) -> product.netPerP1() == null)
                        .thenComparing(product -> product.netPerP1() == null ? BigDecimal.ZERO : product.netPerP1().mean(),
                                Comparator.reverseOrder())
                        .thenComparing(RankedProduct::name))
                .toList();
    }

    private RankedProduct ranked(TypeId product, ProductTree tree, BigDecimal p1CustomsValue, PlanetaryFees fees,
            List<PlanetType> planetTypes, Map<TypeId, List<MonthlyPrice>> months, Map<TypeId, HistoryFigures> figures,
            Map<TypeId, List<DailyPrice>> days) {
        var commodity = tree.commodity(product);
        var planetKinds = planetTypes.stream()
                .filter(planet -> tree.madeOnOnePlanet(product, planet.resources()))
                .map(planet -> new RankedProduct.PlanetKind(planet.id(), kind(planet.name())))
                .toList();
        UnaryOperator<BigDecimal> net = price -> NetValue.perP1(price, commodity.customsValue(), tree.p1Units(product),
                p1CustomsValue, planetKinds.isEmpty(), fees);
        var values = months.getOrDefault(product, List.of()).stream().map(month -> net.apply(month.averagePrice()))
                .toList();
        var trend = Trend.of(days.getOrDefault(product, List.of()).stream()
                .map(day -> new Trend.Day(day.daysBack(), day.averagePrice(), day.volume()))
                .toList(), net);
        var traded = figures.get(product);
        return new RankedProduct(product, sde.itemType(product).map(ItemType::name).orElse("#" + product.value()),
                commodity.tier(), planetKinds, months.containsKey(product), Steadiness.of(values).orElse(null),
                traded == null ? null : traded.unitsPerDay(), trend);
    }

    /** Every P1 is counted at the same value by a customs office. */
    static BigDecimal p1CustomsValue(Map<TypeId, PlanetaryCommodity> commodities) {
        return commodities.values().stream().filter(commodity -> commodity.tier() == 1)
                .map(PlanetaryCommodity::customsValue).findFirst().orElse(BigDecimal.ZERO);
    }

    /** "Planet (Barren)" is a Barren planet. */
    static String kind(String planetTypeName) {
        var open = planetTypeName.indexOf('(');
        return open < 0 || !planetTypeName.endsWith(")") ? planetTypeName
                : planetTypeName.substring(open + 1, planetTypeName.length() - 1);
    }
}
