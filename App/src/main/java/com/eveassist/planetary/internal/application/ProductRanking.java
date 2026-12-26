package com.eveassist.planetary.internal.application;

import com.eveassist.identity.Viewer;
import com.eveassist.market.HistoryFigures;
import com.eveassist.market.MarketHistoryService;
import com.eveassist.market.MonthlyPrice;
import com.eveassist.planetary.internal.domain.NetValue;
import com.eveassist.planetary.internal.domain.PlanetaryFees;
import com.eveassist.planetary.internal.domain.ProductTree;
import com.eveassist.planetary.internal.domain.Steadiness;
import com.eveassist.sde.ItemType;
import com.eveassist.sde.PlanetType;
import com.eveassist.sde.PlanetaryCommodity;
import com.eveassist.sde.SdeService;
import com.eveassist.sde.TypeId;
import java.math.BigDecimal;
import java.util.Comparator;
import java.util.List;
import java.util.Map;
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
     * Every product, the most valuable per P1 first; those with no figures last, by name. A product is taken to be made
     * on one planet when a kind of planet has all its raw resources, and otherwise through a factory planet.
     */
    public List<RankedProduct> rank(Viewer viewer, PlanetaryFees fees) {
        var commodities = sde.planetaryCommodities();
        var tree = new ProductTree(sde.planetarySchematics(), commodities);
        var p1CustomsValue = commodities.values().stream().filter(commodity -> commodity.tier() == 1)
                .map(PlanetaryCommodity::customsValue).findFirst().orElse(BigDecimal.ZERO);
        var products = sde.planetaryProducts();
        var months = history.months(products, MONTHS);
        var figures = history.figures(products);
        var planetTypes = sde.planetTypes();
        return products.stream()
                .map(product -> ranked(product, tree, p1CustomsValue, fees, planetTypes, months, figures))
                .sorted(Comparator
                        .comparing((RankedProduct product) -> product.netPerP1() == null)
                        .thenComparing(product -> product.netPerP1() == null ? BigDecimal.ZERO : product.netPerP1().mean(),
                                Comparator.reverseOrder())
                        .thenComparing(RankedProduct::name))
                .toList();
    }

    private RankedProduct ranked(TypeId product, ProductTree tree, BigDecimal p1CustomsValue, PlanetaryFees fees,
            List<PlanetType> planetTypes, Map<TypeId, List<MonthlyPrice>> months, Map<TypeId, HistoryFigures> figures) {
        var commodity = tree.commodity(product);
        var planetKinds = planetTypes.stream()
                .filter(planet -> planet.resources().containsAll(tree.rawResources(product)))
                .map(planet -> new RankedProduct.PlanetKind(planet.id(), kind(planet.name())))
                .toList();
        var values = months.getOrDefault(product, List.of()).stream()
                .map(month -> NetValue.perP1(month.averagePrice(), commodity.customsValue(), tree.p1Units(product),
                        p1CustomsValue, planetKinds.isEmpty(), fees))
                .toList();
        var traded = figures.get(product);
        return new RankedProduct(product, sde.itemType(product).map(ItemType::name).orElse("#" + product.value()),
                commodity.tier(), planetKinds, months.containsKey(product), Steadiness.of(values).orElse(null),
                traded == null ? null : traded.unitsPerDay());
    }

    /** "Planet (Barren)" is a Barren planet. */
    private static String kind(String planetTypeName) {
        var open = planetTypeName.indexOf('(');
        return open < 0 || !planetTypeName.endsWith(")") ? planetTypeName
                : planetTypeName.substring(open + 1, planetTypeName.length() - 1);
    }
}
