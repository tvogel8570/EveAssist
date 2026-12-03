package com.eveassist.sde.internal;

import com.eveassist.sde.IndustryActivity;
import com.eveassist.sde.IndustryBonus;
import com.eveassist.sde.SecurityFactors;
import com.eveassist.sde.ServiceModule;
import com.eveassist.sde.SolarSystem;
import com.eveassist.sde.StructureRig;
import com.eveassist.sde.TargetFilter;
import com.eveassist.sde.TypeId;
import com.eveassist.sde.UpwellStructure;
import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Component;

/**
 * Loads at start-up what a facility needs from the SDE: the Upwell structures and rigs that change industry jobs, the
 * products each bonus applies to, and the solar systems with their security.
 *
 * <p>The bonuses come from the SDE's industry modifier sources ({@code indModifierSources}, CCP's
 * {@code industryModifierSources}), which say for each structure and rig which activity, which kind (material, time or
 * cost) and which target filter a bonus is for, and name the structure attribute it acts on. A structure's own value of
 * that attribute is a multiplier (the Azbel's 0.8 for time). A rig changes that attribute through one of its dogma
 * effects ({@code dgmEffects.modifierInfo}), whose modifying attribute holds the rig's bonus in percent: 2593 to 2595 for
 * most rigs, 2713 and 2714 for reactor rigs, 2653 for a Thukker rig's material. Following the effect resolved every
 * rig's row on 2026-12-02 (690 rows, none ambiguous).
 */
@Component
public class StructureData {

    /** Engineering Complex, Refinery and Citadel: the structures that run industry jobs. */
    private static final List<Integer> INDUSTRY_STRUCTURE_GROUPS = List.of(1404, 1406, 1657);
    private static final int STRUCTURE_MODULE_CATEGORY = 66;
    /**
     * Outpost Conversion Rigs. They resolve, but carry no security factors (2355 to 2357), so scaling them would be a
     * guess: they are left out.
     */
    private static final int OUTPOST_CONVERSION_RIGS = 1984;
    private static final int HIGH_SEC_FACTOR = 2355;
    /** rigSize, on a structure and on a rig: a structure fits only rigs of its own size (2 medium, 3 large, 4 extra large). */
    private static final int RIG_SIZE = 1547;
    private static final int LOW_SEC_FACTOR = 2356;
    private static final int NULL_SEC_FACTOR = 2357;
    /** canFitShipGroup01 to 20. */
    private static final List<Integer> CAN_FIT_GROUP = List.of(1298, 1299, 1300, 1301, 1872, 1879, 1880, 1881, 2065, 2396,
            2476, 2477, 2478, 2479, 2480, 2481, 2482, 2483, 2484, 2485);
    private static final BigDecimal HUNDRED = BigDecimal.valueOf(100);
    /** canFitShipType1 to 12. */
    private static final List<Integer> CAN_FIT_TYPE = List.of(1302, 1303, 1304, 1305, 1944, 2103, 2463, 2486, 2487, 2488,
            2758, 5948);
    private static final int DISALLOW_IN_HIGH_SEC = 1970;
    private static final int DISALLOW_IN_EMPIRE = 1074;
    /** Structure Engineering Service Module and Structure Resource Processing Service Module (the reactors). */
    private static final List<Integer> SERVICE_MODULE_GROUPS = List.of(1415, 1322);

    private final Map<TypeId, UpwellStructure> structures;
    private final Map<TypeId, StructureRig> rigs;
    private final Map<Integer, TargetFilter> filters;
    private final Map<Integer, SolarSystem> systems;
    private final Map<TypeId, ServiceModule> serviceModules;
    /** The group and category of every published type, for telling whether a filter covers a product. */
    private final Map<TypeId, int[]> groupAndCategory;

    StructureData(JdbcClient jdbc) {
        filters = Map.copyOf(loadFilters(jdbc));
        structures = Map.copyOf(loadStructures(jdbc));
        rigs = Map.copyOf(loadRigs(jdbc));
        var systemsById = new HashMap<Integer, SolarSystem>();
        jdbc.sql("""
                SELECT "solarSystemID", "solarSystemName", "regionID", security FROM sde."mapSolarSystems"
                WHERE security IS NOT NULL
                """).query((rs, row) -> systemsById.put(rs.getInt("solarSystemID"), new SolarSystem(rs.getInt("solarSystemID"),
                        rs.getString("solarSystemName"), rs.getInt("regionID"), rs.getBigDecimal("security"))))
                .list();
        systems = Map.copyOf(systemsById);
        serviceModules = Map.copyOf(loadServiceModules(jdbc));
        var types = new HashMap<TypeId, int[]>();
        jdbc.sql("""
                SELECT t."typeID", t."groupID", g."categoryID" FROM sde."invTypes" t
                JOIN sde."invGroups" g ON g."groupID" = t."groupID" WHERE t.published
                """).query((rs, row) -> types.put(new TypeId(rs.getInt("typeID")),
                        new int[] {rs.getInt("groupID"), rs.getInt("categoryID")}))
                .list();
        groupAndCategory = Map.copyOf(types);
    }

    private static Map<Integer, TargetFilter> loadFilters(JdbcClient jdbc) {
        var names = new LinkedHashMap<Integer, String>();
        jdbc.sql("SELECT \"targetFilterID\", name FROM sde.\"indTargetFilters\"")
                .query((rs, row) -> names.put(rs.getInt("targetFilterID"), rs.getString("name"))).list();
        var categories = new HashMap<Integer, Set<Integer>>();
        jdbc.sql("SELECT \"targetFilterID\", \"categoryID\" FROM sde.\"indTargetFilterCategories\"")
                .query((rs, row) -> categories.computeIfAbsent(rs.getInt("targetFilterID"), key -> new HashSet<>())
                        .add(rs.getInt("categoryID"))).list();
        var groups = new HashMap<Integer, Set<Integer>>();
        jdbc.sql("SELECT \"targetFilterID\", \"groupID\" FROM sde.\"indTargetFilterGroups\"")
                .query((rs, row) -> groups.computeIfAbsent(rs.getInt("targetFilterID"), key -> new HashSet<>())
                        .add(rs.getInt("groupID"))).list();
        var result = new HashMap<Integer, TargetFilter>();
        names.forEach((id, name) -> result.put(id, new TargetFilter(id, name, categories.getOrDefault(id, Set.of()),
                groups.getOrDefault(id, Set.of()))));
        return result;
    }

    /** The structures of the industry groups, each with its own bonuses, which are multipliers on the structure. */
    private static Map<TypeId, UpwellStructure> loadStructures(JdbcClient jdbc) {
        record Row(int type, String name, int group, String activity, String kind, Integer filter, BigDecimal value) {
        }
        var rows = jdbc.sql("""
                SELECT t."typeID", t."typeName", t."groupID", m."activityName", m."modifierType", m."filterID",
                    coalesce(a."valueFloat", a."valueInt")::numeric AS value
                FROM sde."invTypes" t
                LEFT JOIN sde."indModifierSources" m ON m."typeID" = t."typeID"
                LEFT JOIN sde."dgmTypeAttributes" a ON a."typeID" = t."typeID" AND a."attributeID" = m."dogmaAttributeID"
                WHERE t.published AND t."groupID" IN (:groups)
                ORDER BY t."typeID", m."activityName", m."modifierType"
                """).param("groups", INDUSTRY_STRUCTURE_GROUPS)
                .query((rs, row) -> new Row(rs.getInt("typeID"), rs.getString("typeName"), rs.getInt("groupID"),
                        rs.getString("activityName"), rs.getString("modifierType"), rs.getObject("filterID", Integer.class),
                        rs.getBigDecimal("value")))
                .list();
        var bonuses = new LinkedHashMap<Integer, List<IndustryBonus>>();
        var heads = new HashMap<Integer, Row>();
        for (var row : rows) {
            heads.putIfAbsent(row.type(), row);
            var list = bonuses.computeIfAbsent(row.type(), key -> new ArrayList<>());
            var activity = row.activity() == null ? Optional.<IndustryActivity>empty() : IndustryActivity.ofSdeName(row.activity());
            if (activity.isPresent() && row.value() != null) {
                list.add(new IndustryBonus(activity.get(), IndustryBonus.Kind.ofSdeName(row.kind()), row.filter(),
                        BigDecimal.ONE.subtract(row.value()).multiply(HUNDRED)));
            }
        }
        var sizes = new HashMap<Integer, Integer>();
        if (!heads.isEmpty()) {
            jdbc.sql("""
                    SELECT "typeID", coalesce("valueFloat", "valueInt")::int AS size FROM sde."dgmTypeAttributes"
                    WHERE "typeID" IN (:types) AND "attributeID" = :size
                    """).param("types", heads.keySet()).param("size", RIG_SIZE)
                    .query((rs, row) -> sizes.put(rs.getInt("typeID"), rs.getInt("size"))).list();
        }
        var result = new HashMap<TypeId, UpwellStructure>();
        bonuses.forEach((type, list) -> {
            var head = heads.get(type);
            result.put(new TypeId(type), new UpwellStructure(new TypeId(type), head.name(), head.group(), sizes.get(type), list));
        });
        return result;
    }

    /**
     * The rigs that give an industry bonus, with the bonus read through the rig's dogma effect: the attribute the effect
     * modifies on the structure is the one the modifier source names, and the attribute it takes its value from holds
     * the bonus in percent, negative for a reduction.
     */
    private static Map<TypeId, StructureRig> loadRigs(JdbcClient jdbc) {
        record Row(int type, String name, String activity, String kind, Integer filter, BigDecimal value) {
        }
        var rows = jdbc.sql("""
                WITH effect AS (
                    SELECT te."typeID", (j->>'modifiedAttributeID')::int AS modified, (j->>'modifyingAttributeID')::int AS modifying
                    FROM sde."dgmTypeEffects" te
                    JOIN sde."dgmEffects" e ON e."effectID" = te."effectID",
                    jsonb_array_elements(e."modifierInfo"::jsonb) j
                    WHERE e."modifierInfo" LIKE '[%')
                SELECT t."typeID", t."typeName", m."activityName", m."modifierType", m."filterID",
                    coalesce(a."valueFloat", a."valueInt")::numeric AS value
                FROM sde."indModifierSources" m
                JOIN sde."invTypes" t ON t."typeID" = m."typeID" AND t.published
                JOIN sde."invGroups" g ON g."groupID" = t."groupID"
                JOIN effect ON effect."typeID" = m."typeID" AND effect.modified = m."dogmaAttributeID"
                JOIN sde."dgmTypeAttributes" a ON a."typeID" = m."typeID" AND a."attributeID" = effect.modifying
                WHERE g."categoryID" = :rigs AND g."groupID" <> :outposts
                ORDER BY t."typeID", m."activityName", m."modifierType", m."filterID"
                """).param("rigs", STRUCTURE_MODULE_CATEGORY).param("outposts", OUTPOST_CONVERSION_RIGS)
                .query((rs, row) -> new Row(rs.getInt("typeID"), rs.getString("typeName"), rs.getString("activityName"),
                        rs.getString("modifierType"), rs.getObject("filterID", Integer.class), rs.getBigDecimal("value")))
                .list();
        var names = new LinkedHashMap<Integer, String>();
        var bonuses = new HashMap<Integer, List<IndustryBonus>>();
        for (var row : rows) {
            names.putIfAbsent(row.type(), row.name());
            var activity = IndustryActivity.ofSdeName(row.activity());
            if (activity.isPresent()) {
                bonuses.computeIfAbsent(row.type(), key -> new ArrayList<>()).add(new IndustryBonus(activity.get(),
                        IndustryBonus.Kind.ofSdeName(row.kind()), row.filter(), row.value().negate()));
            }
        }
        if (names.isEmpty()) {
            return Map.of();
        }
        var attributes = new HashMap<Integer, Map<Integer, BigDecimal>>();
        var wanted = new ArrayList<Integer>(CAN_FIT_GROUP);
        wanted.addAll(List.of(HIGH_SEC_FACTOR, LOW_SEC_FACTOR, NULL_SEC_FACTOR, RIG_SIZE));
        jdbc.sql("""
                SELECT "typeID", "attributeID", coalesce("valueFloat", "valueInt")::numeric AS value FROM sde."dgmTypeAttributes"
                WHERE "typeID" IN (:types) AND "attributeID" IN (:attributes)
                """).param("types", names.keySet()).param("attributes", wanted)
                .query((rs, row) -> attributes.computeIfAbsent(rs.getInt("typeID"), key -> new HashMap<>())
                        .put(rs.getInt("attributeID"), rs.getBigDecimal("value")))
                .list();
        var result = new HashMap<TypeId, StructureRig>();
        names.forEach((type, name) -> {
            var own = attributes.getOrDefault(type, Map.of());
            var fits = new HashSet<Integer>();
            CAN_FIT_GROUP.forEach(attribute -> {
                if (own.containsKey(attribute)) {
                    fits.add(own.get(attribute).intValue());
                }
            });
            var security = new SecurityFactors(own.get(HIGH_SEC_FACTOR), own.get(LOW_SEC_FACTOR), own.get(NULL_SEC_FACTOR));
            result.put(new TypeId(type), new StructureRig(new TypeId(type), name, fits, own.get(RIG_SIZE).intValue(), security,
                    bonuses.getOrDefault(type, List.of())));
        });
        return result;
    }

    /** The published service modules of the two groups, with their fitting rules. */
    private static Map<TypeId, ServiceModule> loadServiceModules(JdbcClient jdbc) {
        var names = new LinkedHashMap<Integer, String>();
        jdbc.sql("""
                SELECT "typeID", "typeName" FROM sde."invTypes" WHERE published AND "groupID" IN (:groups) ORDER BY "typeID"
                """).param("groups", SERVICE_MODULE_GROUPS)
                .query((rs, row) -> names.put(rs.getInt("typeID"), rs.getString("typeName"))).list();
        if (names.isEmpty()) {
            return Map.of();
        }
        var wanted = new ArrayList<Integer>(CAN_FIT_GROUP);
        wanted.addAll(CAN_FIT_TYPE);
        wanted.addAll(List.of(DISALLOW_IN_HIGH_SEC, DISALLOW_IN_EMPIRE));
        var attributes = new HashMap<Integer, Map<Integer, BigDecimal>>();
        jdbc.sql("""
                SELECT "typeID", "attributeID", coalesce("valueFloat", "valueInt")::numeric AS value FROM sde."dgmTypeAttributes"
                WHERE "typeID" IN (:types) AND "attributeID" IN (:attributes)
                """).param("types", names.keySet()).param("attributes", wanted)
                .query((rs, row) -> attributes.computeIfAbsent(rs.getInt("typeID"), key -> new HashMap<>())
                        .put(rs.getInt("attributeID"), rs.getBigDecimal("value")))
                .list();
        var result = new HashMap<TypeId, ServiceModule>();
        names.forEach((type, name) -> {
            var own = attributes.getOrDefault(type, Map.of());
            var groups = new HashSet<Integer>();
            CAN_FIT_GROUP.forEach(attribute -> Optional.ofNullable(own.get(attribute)).ifPresent(value -> groups.add(value.intValue())));
            var types = new HashSet<Integer>();
            CAN_FIT_TYPE.forEach(attribute -> Optional.ofNullable(own.get(attribute)).ifPresent(value -> types.add(value.intValue())));
            result.put(new TypeId(type), new ServiceModule(new TypeId(type), name, groups, types,
                    flag(own.get(DISALLOW_IN_HIGH_SEC)), flag(own.get(DISALLOW_IN_EMPIRE))));
        });
        return result;
    }

    private static boolean flag(BigDecimal value) {
        return value != null && value.signum() != 0;
    }

    public Optional<ServiceModule> serviceModule(TypeId type) {
        return Optional.ofNullable(serviceModules.get(type));
    }

    public List<UpwellStructure> structures() {
        return structures.values().stream().sorted(Comparator.comparing(UpwellStructure::name)).toList();
    }

    public Optional<UpwellStructure> structure(TypeId type) {
        return Optional.ofNullable(structures.get(type));
    }

    /** The rigs a structure can fit, by name: those for its group, of its size. */
    public List<StructureRig> rigsFor(UpwellStructure structure) {
        return rigs.values().stream().filter(rig -> rig.fits().contains(structure.group()) && rig.size() == structure.rigSize())
                .sorted(Comparator.comparing(StructureRig::name)).toList();
    }

    public Optional<StructureRig> rig(TypeId type) {
        return Optional.ofNullable(rigs.get(type));
    }

    public Optional<TargetFilter> targetFilter(int id) {
        return Optional.ofNullable(filters.get(id));
    }

    /** Whether a bonus for that target filter applies to the type. No filter applies to everything of its activity. */
    public boolean covers(Integer targetFilter, TypeId type) {
        if (targetFilter == null) {
            return true;
        }
        var filter = filters.get(targetFilter);
        var of = groupAndCategory.get(type);
        return filter != null && of != null && filter.covers(of[0], of[1]);
    }

    public Optional<Integer> groupOf(TypeId type) {
        return Optional.ofNullable(groupAndCategory.get(type)).map(of -> of[0]);
    }

    public Optional<SolarSystem> solarSystem(int id) {
        return Optional.ofNullable(systems.get(id));
    }

    /** Systems whose name contains the text, those that start with it first, then by name. */
    public List<SolarSystem> searchSolarSystems(String text, int limit) {
        var wanted = text == null ? "" : text.strip().toLowerCase(Locale.ROOT);
        if (wanted.isEmpty()) {
            return List.of();
        }
        return systems.values().stream()
                .filter(system -> system.name().toLowerCase(Locale.ROOT).contains(wanted))
                .sorted(Comparator.comparing((SolarSystem system) -> !system.name().toLowerCase(Locale.ROOT).startsWith(wanted))
                        .thenComparing(SolarSystem::name))
                .limit(limit).toList();
    }
}
