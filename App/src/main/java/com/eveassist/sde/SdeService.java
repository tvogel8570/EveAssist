package com.eveassist.sde;

import com.eveassist.sde.internal.CelestialData;
import com.eveassist.sde.internal.IndustryData;
import com.eveassist.sde.internal.PlanetaryData;
import com.eveassist.sde.internal.StructureData;
import java.util.Collection;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.stream.Collectors;
import org.springframework.stereotype.Service;

/** Read-only industry data from the SDE, held in memory. */
@Service
public class SdeService {

    private final IndustryData data;
    private final StructureData structures;
    private final CelestialData celestials;

    private final PlanetaryData planetary;

    SdeService(IndustryData data, StructureData structures, CelestialData celestials, PlanetaryData planetary) {
        this.planetary = planetary;
        this.data = data;
        this.structures = structures;
        this.celestials = celestials;
    }

    /** The Upwell structures that run industry jobs, with their own bonuses, by name. */
    public List<UpwellStructure> industryStructures() {
        return structures.structures();
    }

    public Optional<UpwellStructure> industryStructure(TypeId type) {
        return structures.structure(type);
    }

    /** The industry rigs a structure can fit (its group, its size), by name. Outpost Conversion Rigs are left out. */
    public List<StructureRig> rigsFor(UpwellStructure structure) {
        return structures.rigsFor(structure);
    }

    public Optional<StructureRig> rig(TypeId type) {
        return structures.rig(type);
    }

    public Optional<TargetFilter> targetFilter(int id) {
        return structures.targetFilter(id);
    }

    /** Whether a bonus for that target filter applies to the type. A null filter applies to every job of its activity. */
    public boolean covers(Integer targetFilter, TypeId type) {
        return structures.covers(targetFilter, type);
    }

    /** The group of a published type, for rules the SDE's filters do not cover (a super capital, for a tax). */
    public Optional<Integer> groupOf(TypeId type) {
        return structures.groupOf(type);
    }

    /** A structure service module that runs industry jobs, with where it can be fitted. */
    public Optional<ServiceModule> serviceModule(TypeId type) {
        return structures.serviceModule(type);
    }

    public Optional<SolarSystem> solarSystem(int id) {
        return structures.solarSystem(id);
    }

    /** Systems whose name contains the text, those that start with it first. */
    public List<SolarSystem> searchSolarSystems(String text, int limit) {
        return structures.searchSolarSystems(text, limit);
    }

    /** The name of a planet, moon or other place in space, such as "Jita IV - Moon 4". */
    public Optional<String> celestialName(long itemId) {
        return celestials.name(itemId);
    }

    public String version() {
        return data.version();
    }

    public Optional<ItemType> itemType(TypeId id) {
        return data.itemType(id);
    }

    public Optional<Recipe> recipeFor(TypeId product) {
        return data.recipeFor(product);
    }

    /** The manufacturing recipe produced by a blueprint type, when its output is in the SDE. */
    public Optional<Recipe> recipeOfBlueprint(TypeId blueprint) {
        return data.recipeOfBlueprint(blueprint);
    }

    public List<ItemType> searchBuildable(String text, int limit) {
        return data.searchBuildable(text, limit);
    }

    /** Blueprints whose names contain the text, for choosing one to price. */
    public List<ItemType> searchBlueprints(String text, int limit) {
        return data.searchBlueprints(text, limit);
    }

    /** True for an Abyssal (mutated) item type. Names are no guide, so this comes from the SDE's mutaplasmid mappings. */
    public boolean isAbyssal(TypeId id) {
        return data.isAbyssal(id);
    }

    /** The volume of one unit in cubic meters, packaged where it has a packaged volume, for hauling. */
    public Optional<java.math.BigDecimal> unitVolume(TypeId id) {
        return data.unitVolume(id);
    }

    /** Every skill that shortens the manufacturing time of some blueprint, each once. */
    public List<TimeSkill> allTimeSkills() {
        return data.allTimeSkills();
    }

    /** The skills a product's blueprint requires that shorten its manufacturing time (SDE attribute 1982). */
    public List<TimeSkill> timeSkillsOf(TypeId product) {
        return data.timeSkillsOf(product);
    }

    /** The types of the containers items can be kept in: cargo, secure, audit log and freight containers. */
    public Set<TypeId> containerTypes() {
        return data.containerTypes();
    }

    public boolean isBlueprint(TypeId id) {
        return data.isBlueprint(id);
    }

    /** The products a manufacturing blueprint makes that are sold on the market, so that have a price history. */
    public Set<TypeId> marketProducts() {
        return data.marketProducts();
    }

    /** The {@link #marketProducts()} and the materials their blueprints use. */
    public Set<TypeId> marketProductsAndMaterials() {
        var result = new java.util.HashSet<>(data.marketProducts());
        data.marketProducts().forEach(product -> data.recipeFor(product)
                .ifPresent(recipe -> recipe.materials().forEach(material -> result.add(material.material()))));
        return Set.copyOf(result);
    }

    /** The tech level and class of an item a manufacturing blueprint makes, or empty for any other item. */
    public Optional<ProductKind> productKind(TypeId product) {
        return data.productKind(product);
    }

    /** How a Tech II product's blueprint is invented, or empty for one that is not invented (or is not Tech II). */
    public Optional<InventionRecipe> inventionOf(TypeId product) {
        return data.inventionOf(product);
    }

    /** The 8 decryptors an invention can use, in the order of their ids. */
    public List<Decryptor> decryptors() {
        return data.decryptors();
    }

    /** The manufacturing blueprint of a product, or empty for an item none makes. */
    public Optional<Blueprint> blueprintOf(TypeId product) {
        return data.blueprintOf(product);
    }

    /** The manufacturing blueprint of every product that has one. */
    public Map<TypeId, Blueprint> blueprints() {
        return data.blueprints();
    }

    /** Every branch of the game's market tree. */
    public List<MarketGroup> marketGroups() {
        return data.marketGroups();
    }

    /**
     * The {@link #marketProducts()} listed in these branches or anywhere below them, in the order of their ids. A branch
     * that is not in the tree gives nothing. Left out are the products whose recipe needs the product itself (old starbase
     * structures, which cannot be costed) and those with no materials.
     */
    public List<MarketProduct> marketProductsUnder(Collection<Integer> marketGroups) {
        return data.marketProductsUnder(marketGroups);
    }

    /** The planetary industry recipes, by what they make. */
    public Map<TypeId, PlanetarySchematic> planetarySchematics() {
        return planetary.schematics();
    }

    /** Everything planetary industry extracts or makes, by type. */
    public Map<TypeId, PlanetaryCommodity> planetaryCommodities() {
        return planetary.commodities();
    }

    /** The commodities planetary industry makes (P1 to P4), which are sold on the market. */
    public Set<TypeId> planetaryProducts() {
        return planetary.commodities().values().stream().filter(commodity -> commodity.tier() > 0)
                .map(PlanetaryCommodity::type).collect(Collectors.toUnmodifiableSet());
    }

    /** The kinds of planet that have extractors, by name. */
    /** The planets of a solar system, from the sun outwards; empty for a system that has none or is not known. */
    public List<Planet> planetsOf(long solarSystemId) {
        return celestials.planetsOf(solarSystemId);
    }

    public List<PlanetType> planetTypes() {
        return planetary.planetTypes();
    }

    public Set<TypeId> materialTypes() {
        return data.materialTypes();
    }
}
