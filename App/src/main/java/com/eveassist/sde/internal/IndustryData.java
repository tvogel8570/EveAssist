package com.eveassist.sde.internal;

import java.util.HashSet;
import java.util.Collection;
import java.util.ArrayDeque;
import com.eveassist.sde.Blueprint;
import com.eveassist.sde.MarketProduct;
import com.eveassist.sde.ProductKind;
import com.eveassist.sde.Decryptor;
import com.eveassist.sde.InventionRecipe;
import com.eveassist.sde.MarketGroup;
import com.eveassist.sde.ItemType;
import com.eveassist.sde.Recipe;
import com.eveassist.sde.RecipeMaterial;
import com.eveassist.sde.TimeSkill;
import com.eveassist.sde.TypeId;
import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.stream.Collectors;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Component;

/** Loads what costing needs at start-up, so that costing a plan walks memory rather than the database. */
@Component
public class IndustryData {

    private static final int MANUFACTURING = 1;
    private static final int INVENTION = 8;
    private static final int COPYING = 5;
    /** The 8 decryptors an invention can use. Other groups named after decryptors hold no invention modifiers. */
    private static final int GENERIC_DECRYPTOR_GROUP = 1304;
    /** Tech II and Structure Tech II: invention makes these. Activity 8 is also Tech III's reverse engineering. */
    private static final List<Integer> TECH_TWO_META_GROUPS = List.of(2, 53);
    /** The dogma attribute `manufactureTimePerLevel` of a skill. */
    private static final int MANUFACTURE_TIME_PER_LEVEL = 1982;

    private final String version;
    private final Map<TypeId, ItemType> types;
    private final Map<TypeId, Recipe> recipes;
    private final Map<TypeId, Recipe> blueprintRecipes;
    private final Set<TypeId> blueprints;
    private final Set<TypeId> containerTypes;
    private final Set<TypeId> marketProducts;
    private final List<MarketGroup> marketGroups;
    private final Map<TypeId, ProductKind> kinds;
    private final Map<TypeId, Blueprint> blueprintsByProduct;
    /** The market products that can be costed, by the branch they are listed in. */
    private final Map<Integer, List<MarketProduct>> productsByMarketGroup;
    private final Set<TypeId> abyssalTypes;
    private final Map<TypeId, BigDecimal> volumes;
    private final Map<TypeId, List<TimeSkill>> timeSkills;
    private final Map<TypeId, InventionRecipe> inventions;
    private final List<Decryptor> decryptors;

    IndustryData(JdbcClient jdbc) {
        version = jdbc.sql("SELECT name FROM sde.sde_version ORDER BY imported_at DESC LIMIT 1")
                .query(String.class)
                .optional()
                .orElseThrow(() -> new IllegalStateException("The SDE has not been loaded"));
        types = jdbc.sql("""
                SELECT t."typeID", t."typeName", g."groupName"
                FROM sde."invTypes" t JOIN sde."invGroups" g ON g."groupID" = t."groupID"
                WHERE t."typeName" IS NOT NULL
                """)
                .query((rs, row) -> new ItemType(
                        new TypeId(rs.getInt("typeID")), rs.getString("typeName"), rs.getString("groupName")))
                .list().stream()
                .collect(Collectors.toUnmodifiableMap(ItemType::id, type -> type));
        recipes = Map.copyOf(loadRecipes(jdbc));
        blueprintRecipes = Map.copyOf(loadBlueprintRecipes(jdbc, recipes));
        volumes = Map.copyOf(loadVolumes(jdbc));
        timeSkills = Map.copyOf(loadTimeSkills(jdbc));
        // What a mutaplasmid turns an item into. Names are no guide: "50MN Abyssal Microwarpdrive" is one, "Abyssal Trace" is not.
        abyssalTypes = Set.copyOf(jdbc.sql("""
                SELECT DISTINCT "resultingTypeID" FROM sde."dynamicItemAttributeMappings"
                """).query((rs, row) -> new TypeId(rs.getInt("resultingTypeID"))).list());
        // cargo, secure, audit log and freight containers: the groups a player can keep a project's stock in
        containerTypes = Set.copyOf(jdbc.sql("""
                SELECT "typeID" FROM sde."invTypes" WHERE "groupID" IN (12, 340, 448, 649)
                """).query((rs, row) -> new TypeId(rs.getInt("typeID"))).list());
        blueprints = Set.copyOf(jdbc.sql("""
                SELECT DISTINCT p."typeID" FROM sde."industryActivityProducts" p
                JOIN sde."invTypes" t ON t."typeID" = p."typeID" AND t.published
                """).query((rs, row) -> new TypeId(rs.getInt("typeID"))).list());
        marketProducts = Set.copyOf(jdbc.sql("""
                SELECT DISTINCT p."productTypeID" FROM sde."industryActivityProducts" p
                JOIN sde."invTypes" blueprint ON blueprint."typeID" = p."typeID" AND blueprint.published
                JOIN sde."invTypes" product ON product."typeID" = p."productTypeID" AND product.published
                WHERE p."activityID" = :activity AND product."marketGroupID" IS NOT NULL
                """).param("activity", MANUFACTURING)
                .query((rs, row) -> new TypeId(rs.getInt("productTypeID"))).list());
        marketGroups = List.copyOf(jdbc.sql("""
                SELECT "marketGroupID", "parentGroupID", "marketGroupName" FROM sde."invMarketGroups"
                ORDER BY "marketGroupName", "marketGroupID"
                """)
                .query((rs, row) -> new MarketGroup(rs.getInt("marketGroupID"),
                        rs.getObject("parentGroupID", Integer.class), rs.getString("marketGroupName")))
                .list());
        var byProduct = new HashMap<TypeId, Blueprint>();
        jdbc.sql("""
                SELECT p."productTypeID", p."typeID",
                    EXISTS (SELECT 1 FROM sde."crpNPCCorporationTrades" npc WHERE npc."typeID" = p."typeID") AS sold
                FROM sde."industryActivityProducts" p
                JOIN sde."invTypes" b ON b."typeID" = p."typeID" AND b.published
                WHERE p."activityID" = :activity
                """).param("activity", MANUFACTURING)
                .query(rs -> {
                    byProduct.put(new TypeId(rs.getInt("productTypeID")),
                            new Blueprint(new TypeId(rs.getInt("typeID")), rs.getBoolean("sold")));
                });
        blueprintsByProduct = Map.copyOf(byProduct);
        inventions = Map.copyOf(loadInventions(jdbc));
        decryptors = List.copyOf(loadDecryptors(jdbc));
        var allKinds = new HashMap<TypeId, ProductKind>();
        jdbc.sql("""
                SELECT t."typeID", g."groupID", g."categoryID", m."metaGroupID"
                FROM sde."invTypes" t JOIN sde."invGroups" g ON g."groupID" = t."groupID"
                LEFT JOIN sde."invMetaTypes" m ON m."typeID" = t."typeID"
                """)
                .query(rs -> {
                    var type = new TypeId(rs.getInt("typeID"));
                    if (recipes.containsKey(type)) {
                        allKinds.put(type, new ProductKind(
                                ProductKinds.techLevel(rs.getObject("metaGroupID", Integer.class)),
                                ProductKinds.productClass(type.value(), rs.getInt("groupID"), rs.getInt("categoryID")),
                                inventions.containsKey(type)));
                    }
                });
        kinds = Map.copyOf(allKinds);
        productsByMarketGroup = jdbc.sql("""
                SELECT t."typeID", t."marketGroupID", g."groupID", g."categoryID", m."metaGroupID"
                FROM sde."invTypes" t JOIN sde."invGroups" g ON g."groupID" = t."groupID"
                LEFT JOIN sde."invMetaTypes" m ON m."typeID" = t."typeID"
                WHERE t."marketGroupID" IS NOT NULL
                ORDER BY t."typeID"
                """)
                .query((rs, row) -> new MarketProduct(new TypeId(rs.getInt("typeID")), rs.getInt("marketGroupID"),
                        ProductKinds.techLevel(rs.getObject("metaGroupID", Integer.class)),
                        ProductKinds.productClass(rs.getInt("typeID"), rs.getInt("groupID"), rs.getInt("categoryID"))))
                .list().stream()
                .filter(product -> marketProducts.contains(product.type()) && canBeCosted(recipes.get(product.type())))
                .collect(Collectors.groupingBy(MarketProduct::marketGroup));
    }

    private static boolean canBeCosted(Recipe recipe) {
        return recipe != null
                && recipe.materials().stream().noneMatch(material -> material.material().equals(recipe.product()));
    }

    public Map<TypeId, Blueprint> blueprints() {
        return blueprintsByProduct;
    }

    public Optional<Blueprint> blueprintOf(TypeId product) {
        return Optional.ofNullable(blueprintsByProduct.get(product));
    }

    public Optional<ProductKind> productKind(TypeId product) {
        return Optional.ofNullable(kinds.get(product));
    }

    public List<MarketGroup> marketGroups() {
        return marketGroups;
    }

    public List<MarketProduct> marketProductsUnder(Collection<Integer> branches) {
        var children = marketGroups.stream().filter(group -> group.parent() != null)
                .collect(Collectors.groupingBy(MarketGroup::parent));
        var seen = new HashSet<Integer>();
        var open = new ArrayDeque<Integer>(branches);
        while (!open.isEmpty()) {
            var next = open.pop();
            if (seen.add(next)) {
                children.getOrDefault(next, List.of()).forEach(child -> open.push(child.id()));
            }
        }
        return seen.stream().flatMap(group -> productsByMarketGroup.getOrDefault(group, List.of()).stream())
                .sorted(Comparator.comparingInt(product -> product.type().value())).toList();
    }

    public Set<TypeId> marketProducts() {
        return marketProducts;
    }

    private static Map<TypeId, Recipe> loadRecipes(JdbcClient jdbc) {
        record Row(int product, int units, int seconds, int material, long quantity) {
        }
        var rows = jdbc.sql("""
                SELECT p."productTypeID", p.quantity AS units, COALESCE(a.time, 0) AS seconds, m."materialTypeID", m.quantity
                FROM sde."industryActivityProducts" p
                LEFT JOIN sde."industryActivity" a ON a."typeID" = p."typeID" AND a."activityID" = p."activityID"
                JOIN sde."industryActivityMaterials" m ON m."typeID" = p."typeID" AND m."activityID" = p."activityID"
                JOIN sde."invTypes" blueprint ON blueprint."typeID" = p."typeID" AND blueprint.published
                WHERE p."activityID" = :activity
                ORDER BY p."productTypeID", m."materialTypeID"
                """)
                .param("activity", MANUFACTURING)
                .query((rs, row) -> new Row(rs.getInt("productTypeID"), rs.getInt("units"),
                        rs.getInt("seconds"), rs.getInt("materialTypeID"), rs.getLong("quantity")))
                .list();
        var materials = new HashMap<Integer, List<RecipeMaterial>>();
        var units = new HashMap<Integer, Integer>();
        var seconds = new HashMap<Integer, Integer>();
        for (var row : rows) {
            units.put(row.product(), row.units());
            seconds.put(row.product(), row.seconds());
            materials.computeIfAbsent(row.product(), product -> new ArrayList<>())
                    .add(new RecipeMaterial(new TypeId(row.material()), row.quantity()));
        }
        var result = new HashMap<TypeId, Recipe>();
        materials.forEach((product, list) -> result.put(
                new TypeId(product), new Recipe(new TypeId(product), units.get(product), seconds.get(product), list)));
        return result;
    }

    /**
     * The volume of one unit of what manufacturing makes and uses, in cubic meters. Where an item has a packaged volume that is the one
     * (a Vexor is 115,000 m3 assembled and 10,000 packaged, and a ship is hauled packaged). Only types that appear in a recipe are kept.
     */
    private static Map<TypeId, BigDecimal> loadVolumes(JdbcClient jdbc) {
        var volumes = new HashMap<TypeId, BigDecimal>();
        jdbc.sql("""
                SELECT t."typeID", coalesce(t."packagedVolume", t.volume) AS unit_volume FROM sde."invTypes" t
                WHERE coalesce(t."packagedVolume", t.volume) IS NOT NULL AND t."typeID" IN (
                    SELECT "productTypeID" FROM sde."industryActivityProducts" WHERE "activityID" = :activity
                    UNION SELECT "materialTypeID" FROM sde."industryActivityMaterials" WHERE "activityID" = :activity)
                """)
                .param("activity", MANUFACTURING)
                .query((rs, row) -> volumes.put(new TypeId(rs.getInt("typeID")), rs.getBigDecimal("unit_volume")))
                .list();
        return volumes;
    }

    /**
     * For each product, the skills its blueprint requires for manufacturing that save time (attribute 1982). The skill's level
     * that the blueprint requires is not used: the builder's own level counts. The attribute is negative for a saving, and is stored
     * here as a positive percent.
     */
    private static Map<TypeId, List<TimeSkill>> loadTimeSkills(JdbcClient jdbc) {
        var skills = new HashMap<TypeId, List<TimeSkill>>();
        jdbc.sql("""
                SELECT p."productTypeID", s."skillID", abs(coalesce(d."valueFloat", d."valueInt")) AS percent_per_level
                FROM sde."industryActivityProducts" p
                JOIN sde."invTypes" blueprint ON blueprint."typeID" = p."typeID" AND blueprint.published
                JOIN sde."industryActivitySkills" s ON s."typeID" = p."typeID" AND s."activityID" = p."activityID"
                JOIN sde."dgmTypeAttributes" d ON d."typeID" = s."skillID" AND d."attributeID" = :attribute
                WHERE p."activityID" = :activity
                ORDER BY p."productTypeID", s."skillID"
                """)
                .param("activity", MANUFACTURING)
                .param("attribute", MANUFACTURE_TIME_PER_LEVEL)
                .query((rs, row) -> skills.computeIfAbsent(new TypeId(rs.getInt("productTypeID")), key -> new ArrayList<>())
                        .add(new TimeSkill(new TypeId(rs.getInt("skillID")), rs.getBigDecimal("percent_per_level"))))
                .list();
        skills.replaceAll((product, list) -> List.copyOf(list));
        return skills;
    }

    /**
     * For each Tech II product, how its blueprint is invented, from every published Tech I blueprint that can invent it.
     * In the SDE of 2026-12-02 every source had a chance, an invention time and a copying time.
     */
    private static Map<TypeId, InventionRecipe> loadInventions(JdbcClient jdbc) {
        record Key(int product, int blueprint, int source) {
        }
        var sources = new java.util.LinkedHashMap<Key, InventionRecipe.Source>();
        jdbc.sql("""
                SELECT made."productTypeID" AS product, inv."productTypeID" AS blueprint, inv."typeID" AS source, inv.quantity AS runs,
                    prob.probability AS chance, it.time AS invention_seconds, ct.time AS copying_seconds
                FROM sde."industryActivityProducts" inv
                JOIN sde."invTypes" source ON source."typeID" = inv."typeID" AND source.published
                JOIN sde."invTypes" result ON result."typeID" = inv."productTypeID" AND result.published
                JOIN sde."industryActivityProducts" made ON made."typeID" = inv."productTypeID" AND made."activityID" = :manufacturing
                JOIN sde."invMetaTypes" meta ON meta."typeID" = made."productTypeID" AND meta."metaGroupID" IN (:techTwo)
                JOIN sde."industryActivityProbabilities" prob ON prob."typeID" = inv."typeID"
                    AND prob."activityID" = inv."activityID" AND prob."productTypeID" = inv."productTypeID"
                JOIN sde."industryActivity" it ON it."typeID" = inv."typeID" AND it."activityID" = inv."activityID"
                JOIN sde."industryActivity" ct ON ct."typeID" = inv."typeID" AND ct."activityID" = :copying
                WHERE inv."activityID" = :invention
                ORDER BY made."productTypeID", inv."typeID"
                """)
                .param("manufacturing", MANUFACTURING).param("invention", INVENTION).param("copying", COPYING)
                .param("techTwo", TECH_TWO_META_GROUPS)
                .query((rs, row) -> sources.put(
                        new Key(rs.getInt("product"), rs.getInt("blueprint"), rs.getInt("source")),
                        new InventionRecipe.Source(new TypeId(rs.getInt("source")), List.of(), rs.getBigDecimal("chance"),
                                rs.getInt("runs"), rs.getInt("invention_seconds"), rs.getInt("copying_seconds"))))
                .list();
        var datacores = new HashMap<Integer, List<RecipeMaterial>>();
        jdbc.sql("""
                SELECT "typeID", "materialTypeID", quantity FROM sde."industryActivityMaterials"
                WHERE "activityID" = :invention ORDER BY "typeID", "materialTypeID"
                """).param("invention", INVENTION)
                .query((rs, row) -> datacores.computeIfAbsent(rs.getInt("typeID"), key -> new ArrayList<>())
                        .add(new RecipeMaterial(new TypeId(rs.getInt("materialTypeID")), rs.getLong("quantity"))))
                .list();
        var byProduct = new java.util.LinkedHashMap<Key, List<InventionRecipe.Source>>();
        sources.forEach((key, source) -> byProduct
                .computeIfAbsent(new Key(key.product(), key.blueprint(), 0), ignored -> new ArrayList<>())
                .add(new InventionRecipe.Source(source.blueprint(),
                        datacores.getOrDefault(source.blueprint().value(), List.of()), source.chance(), source.runs(),
                        source.inventionSeconds(), source.copyingSeconds())));
        var result = new HashMap<TypeId, InventionRecipe>();
        byProduct.forEach((key, list) -> result.put(new TypeId(key.product()),
                new InventionRecipe(new TypeId(key.product()), new TypeId(key.blueprint()), list)));
        return result;
    }

    /** The decryptors of the generic group that are published, with their four invention modifiers. */
    private static List<Decryptor> loadDecryptors(JdbcClient jdbc) {
        return jdbc.sql("""
                SELECT t."typeID",
                    max(coalesce(a."valueFloat", a."valueInt")) FILTER (WHERE a."attributeID" = 1112) AS chance,
                    max(coalesce(a."valueFloat", a."valueInt")) FILTER (WHERE a."attributeID" = 1124) AS runs,
                    max(coalesce(a."valueFloat", a."valueInt")) FILTER (WHERE a."attributeID" = 1113) AS me,
                    max(coalesce(a."valueFloat", a."valueInt")) FILTER (WHERE a."attributeID" = 1114) AS te
                FROM sde."invTypes" t
                JOIN sde."dgmTypeAttributes" a ON a."typeID" = t."typeID"
                WHERE t."groupID" = :decryptors AND t.published
                GROUP BY t."typeID"
                ORDER BY t."typeID"
                """).param("decryptors", GENERIC_DECRYPTOR_GROUP)
                .query((rs, row) -> new Decryptor(new TypeId(rs.getInt("typeID")),
                        BigDecimal.valueOf(rs.getDouble("chance")), (int) Math.round(rs.getDouble("runs")),
                        (int) Math.round(rs.getDouble("me")), (int) Math.round(rs.getDouble("te"))))
                .list();
    }

    public Optional<InventionRecipe> inventionOf(TypeId product) {
        return Optional.ofNullable(inventions.get(product));
    }

    public List<Decryptor> decryptors() {
        return decryptors;
    }

    private static Map<TypeId, Recipe> loadBlueprintRecipes(JdbcClient jdbc, Map<TypeId, Recipe> recipes) {
        return jdbc.sql("""
                SELECT p."typeID" AS blueprint_type, p."productTypeID" AS product_type
                FROM sde."industryActivityProducts" p
                JOIN sde."invTypes" blueprint ON blueprint."typeID" = p."typeID" AND blueprint.published
                WHERE p."activityID" = :activity
                ORDER BY p."typeID", p."productTypeID"
                """)
                .param("activity", MANUFACTURING)
                .query((rs, row) -> Map.entry(new TypeId(rs.getInt("blueprint_type")),
                        new TypeId(rs.getInt("product_type"))))
                .list().stream()
                .filter(entry -> recipes.containsKey(entry.getValue()))
                .collect(Collectors.toMap(Map.Entry::getKey, entry -> recipes.get(entry.getValue()), (first, ignored) -> first));
    }

    public String version() {
        return version;
    }

    public Optional<ItemType> itemType(TypeId id) {
        return Optional.ofNullable(types.get(id));
    }

    public Optional<Recipe> recipeFor(TypeId product) {
        return Optional.ofNullable(recipes.get(product));
    }

    /** The manufacturing recipe produced by a blueprint type, when its output is in the SDE. */
    public Optional<Recipe> recipeOfBlueprint(TypeId blueprint) {
        return Optional.ofNullable(blueprintRecipes.get(blueprint));
    }

    /** Names that start with the text come first. */
    public List<ItemType> searchBuildable(String text, int limit) {
        var wanted = text.trim().toLowerCase(Locale.ROOT);
        if (wanted.isEmpty()) {
            return List.of();
        }
        return recipes.keySet().stream()
                .map(types::get)
                .filter(type -> type != null && type.name().toLowerCase(Locale.ROOT).contains(wanted))
                .sorted(Comparator
                        .comparing((ItemType type) -> !type.name().toLowerCase(Locale.ROOT).startsWith(wanted))
                        .thenComparing(ItemType::name))
                .limit(limit)
                .toList();
    }

    /** Blueprints, found by name. Names that start with the text come first. */
    public List<ItemType> searchBlueprints(String text, int limit) {
        var wanted = text.trim().toLowerCase(Locale.ROOT);
        if (wanted.isEmpty()) {
            return List.of();
        }
        return blueprints.stream()
                .map(types::get)
                .filter(type -> type != null && type.name().toLowerCase(Locale.ROOT).contains(wanted))
                .sorted(Comparator
                        .comparing((ItemType type) -> !type.name().toLowerCase(Locale.ROOT).startsWith(wanted))
                        .thenComparing(ItemType::name))
                .limit(limit)
                .toList();
    }

    /** True for the types a mutaplasmid produces, whose value depends on the attributes each item was rolled with. */
    public boolean isAbyssal(TypeId id) {
        return abyssalTypes.contains(id);
    }

    public Set<TypeId> containerTypes() {
        return containerTypes;
    }

    public boolean isBlueprint(TypeId id) {
        return blueprints.contains(id);
    }

    /** The volume of one unit, the packaged volume where there is one. Empty for a type no recipe makes or uses. */
    public Optional<BigDecimal> unitVolume(TypeId id) {
        return Optional.ofNullable(volumes.get(id));
    }

    /** The skills the product's blueprint requires that shorten its manufacturing time, with the percent each level saves. */
    public List<TimeSkill> timeSkillsOf(TypeId product) {
        return timeSkills.getOrDefault(product, List.of());
    }

    /** Every skill that shortens the time of some product's blueprint, each once. */
    public List<TimeSkill> allTimeSkills() {
        return timeSkills.values().stream().flatMap(List::stream).distinct().toList();
    }

    public Set<TypeId> materialTypes() {
        return recipes.values().stream()
                .flatMap(recipe -> recipe.materials().stream())
                .map(RecipeMaterial::material)
                .collect(Collectors.toUnmodifiableSet());
    }
}
