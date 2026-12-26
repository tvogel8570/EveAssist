package com.eveassist.planetary.internal.domain;

import com.eveassist.sde.PlanetaryCommodity;
import com.eveassist.sde.PlanetarySchematic;
import com.eveassist.sde.TypeId;
import java.math.BigDecimal;
import java.math.MathContext;
import java.util.HashMap;
import java.util.HashSet;
import java.util.Map;
import java.util.Set;

/** What each commodity is made from, all the way down to the raw resources. */
public class ProductTree {

    private final Map<TypeId, PlanetarySchematic> schematics;
    private final Map<TypeId, PlanetaryCommodity> commodities;
    private final Map<TypeId, BigDecimal> p1Units = new HashMap<>();
    private final Map<TypeId, Set<TypeId>> rawResources = new HashMap<>();

    public ProductTree(Map<TypeId, PlanetarySchematic> schematics, Map<TypeId, PlanetaryCommodity> commodities) {
        this.schematics = Map.copyOf(schematics);
        this.commodities = Map.copyOf(commodities);
        commodities.forEach((type, commodity) -> {
            if (commodity.tier() > 0) {
                p1Units.put(type, countP1Units(type));
            }
            rawResources.put(type, findRawResources(type));
        });
    }

    public PlanetaryCommodity commodity(TypeId type) {
        return require(commodities.get(type), type);
    }

    /** The P1 units that go into one item of a product: 1 for a P1, 16 for a P2. */
    public BigDecimal p1Units(TypeId product) {
        return require(p1Units.get(product), product);
    }

    /** The raw resources a product starts from. */
    public Set<TypeId> rawResources(TypeId type) {
        return require(rawResources.get(type), type);
    }

    /**
     * Whether one colony on a planet with these resources can make a product from the ground up. A P3 or P4 never can:
     * the extractors and factories for it do not fit under one command center.
     */
    public boolean madeOnOnePlanet(TypeId product, Set<TypeId> planetResources) {
        return commodity(product).tier() <= 2 && planetResources.containsAll(rawResources(product));
    }

    private BigDecimal countP1Units(TypeId type) {
        if (commodity(type).tier() == 1) {
            return BigDecimal.ONE;
        }
        var schematic = schematic(type);
        var total = schematic.inputs().stream()
                .map(input -> countP1Units(input.material()).multiply(BigDecimal.valueOf(input.quantity())))
                .reduce(BigDecimal.ZERO, BigDecimal::add);
        return total.divide(BigDecimal.valueOf(schematic.quantity()), MathContext.DECIMAL64);
    }

    private Set<TypeId> findRawResources(TypeId type) {
        if (commodity(type).tier() == 0) {
            return Set.of(type);
        }
        var result = new HashSet<TypeId>();
        schematic(type).inputs().forEach(input -> result.addAll(findRawResources(input.material())));
        return Set.copyOf(result);
    }

    private PlanetarySchematic schematic(TypeId type) {
        return require(schematics.get(type), type);
    }

    private static <T> T require(T value, TypeId type) {
        if (value == null) {
            throw new IllegalArgumentException("Planetary industry knows nothing of this about type " + type.value());
        }
        return value;
    }
}
