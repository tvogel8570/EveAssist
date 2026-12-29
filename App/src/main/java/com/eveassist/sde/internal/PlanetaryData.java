package com.eveassist.sde.internal;

import com.eveassist.sde.PlanetType;
import com.eveassist.sde.PlanetaryCommodity;
import com.eveassist.sde.PlanetarySchematic;
import com.eveassist.sde.RecipeMaterial;
import com.eveassist.sde.TypeId;
import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;
import java.util.stream.Collectors;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Component;

/** Loads at start-up what planetary industry needs from the SDE: the recipes, the commodities and the planet types. */
@Component
public class PlanetaryData {

    /** The commodity groups, and the tier each holds: the three raw resource groups, then P1 to P4. */
    private static final Map<Integer, Integer> TIER_OF_GROUP =
            Map.of(1032, 0, 1033, 0, 1035, 0, 1042, 1, 1034, 2, 1040, 3, 1041, 4);
    private static final int EXTRACTOR_GROUP = 1026;
    /** harvesterType: what an extractor takes out of the ground. */
    private static final int HARVESTED_TYPE = 709;
    /** planetRestriction: the planet type a building can be put on. */
    private static final int PLANET_RESTRICTION = 1632;
    /** importTaxMultiplier: what a customs office counts a unit as worth. exportTaxMultiplier holds the same value. */
    private static final int CUSTOMS_VALUE = 1640;

    private final Map<TypeId, PlanetarySchematic> schematics;
    private final Map<TypeId, PlanetaryCommodity> commodities;
    private final List<PlanetType> planetTypes;

    PlanetaryData(JdbcClient jdbc) {
        schematics = Map.copyOf(loadSchematics(jdbc));
        commodities = Map.copyOf(loadCommodities(jdbc));
        planetTypes = List.copyOf(loadPlanetTypes(jdbc));
    }

    /** The recipes, by what they make. */
    public Map<TypeId, PlanetarySchematic> schematics() {
        return schematics;
    }

    public Map<TypeId, PlanetaryCommodity> commodities() {
        return commodities;
    }

    public List<PlanetType> planetTypes() {
        return planetTypes;
    }

    private static Map<TypeId, PlanetarySchematic> loadSchematics(JdbcClient jdbc) {
        record Line(int schematic, int seconds, TypeId type, long quantity, boolean input) {
        }
        var lines = jdbc.sql("""
                SELECT s."schematicID", s."cycleTime", m."typeID", m.quantity, m."isInput"
                FROM sde."planetSchematics" s
                JOIN sde."planetSchematicsTypeMap" m ON m."schematicID" = s."schematicID"
                ORDER BY s."schematicID", m."typeID"
                """)
                .query((rs, row) -> new Line(rs.getInt("schematicID"), rs.getInt("cycleTime"),
                        new TypeId(rs.getInt("typeID")), rs.getLong("quantity"), rs.getBoolean("isInput")))
                .list();
        var result = new HashMap<TypeId, PlanetarySchematic>();
        lines.stream().collect(Collectors.groupingBy(Line::schematic)).values().forEach(of -> {
            var inputs = of.stream().filter(Line::input).map(line -> new RecipeMaterial(line.type(), line.quantity())).toList();
            of.stream().filter(line -> !line.input()).findFirst().ifPresent(output -> result.put(output.type(),
                    new PlanetarySchematic(output.schematic(), output.type(), output.quantity(), output.seconds(), inputs)));
        });
        return result;
    }

    private static Map<TypeId, PlanetaryCommodity> loadCommodities(JdbcClient jdbc) {
        var result = new HashMap<TypeId, PlanetaryCommodity>();
        jdbc.sql("""
                SELECT t."typeID", t."groupID", coalesce(a."valueFloat", a."valueInt") AS value
                FROM sde."invTypes" t
                JOIN sde."dgmTypeAttributes" a ON a."typeID" = t."typeID" AND a."attributeID" = :customsValue
                WHERE t."groupID" IN (:groups) AND t.published
                """)
                .param("customsValue", CUSTOMS_VALUE).param("groups", TIER_OF_GROUP.keySet())
                .query(rs -> {
                    var type = new TypeId(rs.getInt("typeID"));
                    result.put(type, new PlanetaryCommodity(type, TIER_OF_GROUP.get(rs.getInt("groupID")),
                            BigDecimal.valueOf(rs.getDouble("value"))));
                });
        return result;
    }

    /** A planet type is one that has an extractor. Shattered planets have none. */
    private static List<PlanetType> loadPlanetTypes(JdbcClient jdbc) {
        var resources = new TreeMap<Integer, Set<TypeId>>();
        var names = new HashMap<Integer, String>();
        jdbc.sql("""
                SELECT p."typeID" AS planet, p."typeName" AS name,
                    CAST(coalesce(h."valueFloat", h."valueInt") AS integer) AS resource
                FROM sde."invTypes" e
                JOIN sde."dgmTypeAttributes" h ON h."typeID" = e."typeID" AND h."attributeID" = :harvested
                JOIN sde."dgmTypeAttributes" r ON r."typeID" = e."typeID" AND r."attributeID" = :restriction
                JOIN sde."invTypes" p ON p."typeID" = CAST(coalesce(r."valueFloat", r."valueInt") AS integer)
                WHERE e."groupID" = :extractors AND e.published
                """)
                .param("harvested", HARVESTED_TYPE).param("restriction", PLANET_RESTRICTION)
                .param("extractors", EXTRACTOR_GROUP)
                .query(rs -> {
                    var planet = rs.getInt("planet");
                    names.put(planet, rs.getString("name"));
                    resources.computeIfAbsent(planet, p -> new java.util.HashSet<>())
                            .add(new TypeId(rs.getInt("resource")));
                });
        var result = new ArrayList<PlanetType>();
        resources.forEach((planet, of) -> result.add(new PlanetType(new TypeId(planet), names.get(planet), of)));
        result.sort(Comparator.comparing(PlanetType::name));
        return result;
    }
}
