package com.eveassist.industry.internal.project.application;

import com.eveassist.identity.ReadsNoAccountData;
import com.eveassist.industry.internal.costing.domain.Costing;
import com.eveassist.industry.internal.costing.domain.LineCost;
import com.eveassist.industry.internal.costing.domain.PlanProduct;
import com.eveassist.industry.internal.project.domain.Project;
import com.eveassist.industry.internal.project.domain.ProjectItem;
import com.eveassist.sde.Blueprint;
import com.eveassist.sde.Decryptor;
import com.eveassist.sde.InventionRecipe;
import com.eveassist.sde.ProductKind;
import com.eveassist.sde.Recipe;
import com.eveassist.sde.SdeService;
import com.eveassist.sde.TimeSkill;
import com.eveassist.sde.TypeId;
import java.math.BigDecimal;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.stream.Collectors;
import org.springframework.stereotype.Component;

/** What a project's products need, read from the SDE: the items it could use, and which of them are parts. */
@Component
@ReadsNoAccountData
public class ProjectRecipes {

    private final SdeService sde;

    ProjectRecipes(SdeService sde) {
        this.sde = sde;
    }

    /**
     * Everything the products could need, bought or built, because an edit can change which. The project keeps a price for each,
     * so that buying or building a part never needs a new one.
     */
    public Set<TypeId> requiredTypes(List<PlanProduct> products) {
        var types = new java.util.HashSet<TypeId>();
        new Costing(sde::recipeFor, type -> Optional.empty()).cost(products).lines().forEach(line -> types.add(line.type()));
        types.addAll(inventionTypes(types));
        return Set.copyOf(types);
    }

    /**
     * What inventing the invented Tech II items among these takes that a project prices (step 3 of
     * documentation/architecture/invention-in-plans-and-projects.md): the datacores of every source, every decryptor, since the
     * cheapest is only known when each is costed, and the Tech I blueprints no NPC sells, whose copies are priced from contracts.
     * Whether the item is built from invented copies yet does not matter, so that switching it needs no new price.
     */
    Set<TypeId> inventionTypes(Set<TypeId> types) {
        var needed = new java.util.HashSet<TypeId>();
        var contracts = contractBlueprints();
        for (var type : types) {
            if (sde.productKind(type).filter(ProductKind::invented).isEmpty()) {
                continue;
            }
            sde.inventionOf(type).ifPresent(recipe -> {
                recipe.sources().forEach(source -> {
                    source.datacores().forEach(datacore -> needed.add(datacore.material()));
                    if (contracts.contains(source.blueprint())) {
                        needed.add(source.blueprint());
                    }
                });
                sde.decryptors().forEach(decryptor -> needed.add(decryptor.type()));
            });
        }
        return needed;
    }

    /** True for a blueprint whose copies a project prices from contracts, per run: one no NPC sells. */
    public boolean pricedFromContracts(TypeId type) {
        return contractBlueprints().contains(type);
    }

    private Set<TypeId> contractBlueprints() {
        return sde.blueprints().values().stream().filter(blueprint -> !blueprint.soldByNpcs()).map(Blueprint::type)
                .collect(Collectors.toUnmodifiableSet());
    }

    /** True for an item whose blueprint is invented, which a project can build from invented copies. */
    public boolean invented(TypeId type) {
        return sde.productKind(type).filter(ProductKind::invented).isPresent() && sde.inventionOf(type).isPresent();
    }

    /**
     * How the project makes an item: its own choice, or with none, invented copies when the project invents by default and the
     * item's blueprint is invented, and otherwise a typed blueprint at ME 10 / TE 20. The one place that says so, for costing
     * and for the page.
     */
    public ProjectItem itemOf(Project project, TypeId type) {
        var chosen = project.items().get(type);
        if (chosen != null) {
            return chosen;
        }
        return project.invention().byDefault() && invented(type) ? ProjectItem.invented(type) : ProjectItem.typed(type);
    }

    public Optional<InventionRecipe> inventionOf(TypeId type) {
        return sde.inventionOf(type);
    }

    public List<Decryptor> decryptors() {
        return sde.decryptors();
    }

    public Optional<Recipe> recipeOfBlueprint(TypeId blueprint) {
        return sde.recipeOfBlueprint(blueprint);
    }

    /**
     * The materials of the Tech I products these invented types are copied from, whose adjusted prices give the copying fee.
     * A project does not otherwise need them.
     */
    public Set<TypeId> techOneMaterials(java.util.Collection<TypeId> inventedTypes) {
        var materials = new java.util.HashSet<TypeId>();
        for (var type : inventedTypes) {
            sde.inventionOf(type).ifPresent(recipe -> recipe.sources().forEach(source -> sde.recipeOfBlueprint(source.blueprint())
                    .ifPresent(techOne -> techOne.materials().forEach(material -> materials.add(material.material())))));
        }
        return materials;
    }

    /** True for a part the project shows: it has a blueprint, is not a product, and is not hidden below a part that is bought. */
    boolean isPart(Project project, TypeId type) {
        if (project.hasProduct(type)) {
            return false;
        }
        return new Costing(sde::recipeFor, item -> Optional.empty()).cost(project.products(), project.boughtParts()).lines()
                .stream().anyMatch(line -> line.type().equals(type) && line.buildable());
    }

    /** Only an item with a blueprint can be a product, or have a blueprint chosen for it. */
    boolean isBuildable(TypeId type) {
        return sde.recipeFor(type).isPresent();
    }

    /** What the project builds, in the order costing reaches it: the products, the parts not bought, and the parts of those. */
    public Set<TypeId> builtItems(Project project) {
        return new Costing(sde::recipeFor, type -> Optional.empty()).cost(project.products(), project.boughtParts()).lines()
                .stream().filter(LineCost::built).map(LineCost::type)
                .collect(Collectors.toCollection(java.util.LinkedHashSet::new));
    }

    /** The parts one product needs, at any depth, as far as the bought parts let the project see them. */
    Set<TypeId> partsOf(PlanProduct product, Set<TypeId> boughtParts) {
        return new Costing(sde::recipeFor, type -> Optional.empty()).cost(List.of(product), boughtParts).lines().stream()
                .filter(line -> line.buildable() && !line.type().equals(product.type())).map(LineCost::type).collect(Collectors.toUnmodifiableSet());
    }

    /** The parts the project shows, each with whether it is bought: items with a blueprint that are not products and not hidden below a part that is bought. */
    List<TypeId> visibleParts(Project project) {
        return new Costing(sde::recipeFor, type -> Optional.empty()).cost(project.products(), project.boughtParts()).lines().stream()
                .filter(line -> line.buildable() && !project.hasProduct(line.type())).map(LineCost::type).toList();
    }

    public String groupName(TypeId type) {
        return sde.itemType(type).map(item -> item.groupName()).orElse("");
    }

    public Optional<Recipe> recipeFor(TypeId type) {
        return sde.recipeFor(type);
    }

    /** The skills the item's blueprint requires that shorten its time, which the project types the builder's levels for. */
    public List<TimeSkill> allTimeSkills() {
        return sde.allTimeSkills();
    }

    public List<TimeSkill> timeSkills(TypeId type) {
        return sde.timeSkillsOf(type);
    }

    public Optional<BigDecimal> unitVolume(TypeId type) {
        return sde.unitVolume(type);
    }

    public String sdeVersion() {
        return sde.version();
    }

    public String name(TypeId type) {
        return sde.itemType(type).map(item -> item.name()).orElse("#" + type.value());
    }
}
