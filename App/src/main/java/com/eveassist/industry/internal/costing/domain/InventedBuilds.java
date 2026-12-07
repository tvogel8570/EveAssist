package com.eveassist.industry.internal.costing.domain;

import com.eveassist.sde.Decryptor;
import com.eveassist.sde.InventionRecipe;
import com.eveassist.sde.Recipe;
import com.eveassist.sde.TypeId;
import java.math.BigDecimal;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.function.Function;

/**
 * How an invented Tech II type can be built: its invented copies, one for each decryptor option, and what the research
 * facility lacks for them. Shared by the analysis and by projects, so that both cost an invented item alike
 * (documentation/architecture/invention-in-plans-and-projects.md). It reads nothing, and works each type out once. Not safe
 * to share between threads.
 */
public final class InventedBuilds {

    /** Why a research facility cannot run one of the two jobs. */
    public enum Gap {
        /** It has no cost index for the activity. */
        MISSING_INDEX,
        /** None of its services runs the activity. */
        NOT_OFFERED
    }

    /**
     * The invented copies of a type and the research facility's gaps for them.
     *
     * @param options one copy for no decryptor and for each decryptor, as {@link InventionCosting#options} gives them; empty
     *        when no Tech I copy can be had
     * @param inventionGap why it cannot be invented there, or null
     * @param copyingGap why its Tech I blueprint cannot be copied there, or null; a copy bought from contracts needs no
     *        copying
     */
    public record Invention(List<InventedCopy> options, Gap inventionGap, Gap copyingGap) {

        public Invention {
            options = List.copyOf(options);
        }

        /**
         * The copies a type can really be built from: priced, at a facility that invents it, and copied there unless the Tech
         * I copy is bought. None when the research facility cannot invent it.
         */
        public List<InventedCopy> usable() {
            if (inventionGap != null) {
                return List.of();
            }
            return options.stream().filter(InventedCopy::priced)
                    .filter(copy -> copy.techOneCopyBought() || copyingGap == null)
                    .toList();
        }
    }

    private final Function<TypeId, Optional<InventionRecipe>> recipes;
    private final List<Decryptor> decryptors;
    private final Function<TypeId, Optional<Recipe>> recipesOfBlueprints;
    private final InventionCosting costing;
    private final ResearchAnswers research;
    private final InventionCosting.Skills skills;
    private final Map<TypeId, Invention> known = new HashMap<>();

    /**
     * @param recipes how the blueprint of a Tech II product is invented
     * @param decryptors the decryptors an attempt can use, each tried
     * @param recipesOfBlueprints the manufacturing recipe of a blueprint, for the Tech I product of a source
     * @param costing works out each copy, with its prices and Tech I copies
     * @param research what the research facility gives copying and invention, or null when none is chosen: the jobs then
     *        have no install cost, and the caller says so
     * @param skills the skills of whoever invents
     */
    public InventedBuilds(
            Function<TypeId, Optional<InventionRecipe>> recipes, List<Decryptor> decryptors,
            Function<TypeId, Optional<Recipe>> recipesOfBlueprints, InventionCosting costing, ResearchAnswers research,
            InventionCosting.Skills skills) {
        this.recipes = recipes;
        this.decryptors = List.copyOf(decryptors);
        this.recipesOfBlueprints = recipesOfBlueprints;
        this.costing = costing;
        this.research = research;
        this.skills = skills;
    }

    /** The copies of a type whose blueprint is invented, and the research facility's gaps for them, worked out once. */
    public Invention of(TypeId type) {
        var made = known.get(type);
        if (made == null) {
            made = work(type);
            known.put(type, made);
        }
        return made;
    }

    private Invention work(TypeId type) {
        var recipe = recipes.apply(type).orElseThrow();
        var techOne = recipesOfBlueprints.apply(recipe.sources().getFirst().blueprint()).map(Recipe::product).orElseThrow();
        var copyingTerms = FacilityTerms.NONE;
        var inventionTerms = FacilityTerms.NONE;
        Gap inventionGap = null;
        Gap copyingGap = null;
        if (research != null) {
            switch (research.invention().apply(type)) {
                case FacilityAnswer.Terms(var terms) -> inventionTerms = terms;
                case FacilityAnswer.MissingIndex ignored -> inventionGap = Gap.MISSING_INDEX;
                case FacilityAnswer.NotOffered ignored -> inventionGap = Gap.NOT_OFFERED;
            }
            switch (research.copying().apply(techOne)) {
                case FacilityAnswer.Terms(var terms) -> copyingTerms = terms;
                case FacilityAnswer.MissingIndex ignored -> copyingGap = Gap.MISSING_INDEX;
                case FacilityAnswer.NotOffered ignored -> copyingGap = Gap.NOT_OFFERED;
            }
        }
        var options = costing.options(recipe, decryptors, new InventionCosting.Terms(copyingTerms, inventionTerms, skills));
        return new Invention(options, inventionGap, copyingGap);
    }

    /**
     * A type built from an invented copy: the copy's ME and TE with the manufacturing job's facility and builder, its cost per
     * run, and no job larger than one copy's runs.
     *
     * @param manufacturing the terms the type's manufacturing job would have with a blueprint of its own
     */
    public static PartChoice.Build way(InventedCopy copy, JobTerms manufacturing) {
        BigDecimal perRun = copy.perRun();
        return new PartChoice.Build(new JobTerms(copy.me(), copy.te(), manufacturing.facility(), manufacturing.builder()), perRun,
                (long) copy.runs());
    }
}
