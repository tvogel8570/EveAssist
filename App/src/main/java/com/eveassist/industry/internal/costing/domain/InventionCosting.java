package com.eveassist.industry.internal.costing.domain;

import com.eveassist.sde.Decryptor;
import com.eveassist.sde.InventionRecipe;
import com.eveassist.sde.Recipe;
import com.eveassist.sde.RecipeMaterial;
import com.eveassist.sde.TypeId;
import java.math.BigDecimal;
import java.math.MathContext;
import java.math.RoundingMode;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Optional;
import java.util.function.Function;

/**
 * Works out what an invented Tech II copy costs (see {@link InventedCopy}). It reads nothing: recipes and prices arrive as
 * functions, as in {@link Costing}. The rules were read in the game on 2026-12-02 (requirements, Costing components,
 * readings I1 to I3):
 *
 * <ul>
 * <li>the chance is the base times {@code 1 + (science 1 + science 2) / 30 + encryption / 40}, times the decryptor's
 * multiplier, and the decryptor's runs, ME and TE are added to the base of the result (runs, ME 2, TE 4);</li>
 * <li>an invention job's install cost is the manufacturing rule ({@link JobCosting#installCostLines}) on a job cost base of
 * 2% of the Tech II product's estimated item value, and a decryptor changes neither the cost nor the time;</li>
 * <li>its time is the SDE's less the structure's and rigs' time bonuses and Advanced Industry (3% a level).</li>
 * </ul>
 *
 * Copying, read the same day (C1 and C2), is charged the same way on 2% of the Tech I product's value a run, with its own
 * index and the research rig's cost bonus, and its time is shortened by the Science skill too (5% a level).
 */
public final class InventionCosting {

    /** The share of the estimated item value that copying and invention jobs are charged on. */
    public static final BigDecimal JOB_COST_BASE = new BigDecimal("0.02");
    /** The ME and TE of a copy invented with no decryptor, which a decryptor then changes. */
    public static final int BASE_ME = 2;
    public static final int BASE_TE = 4;
    private static final MathContext PRECISION = MathContext.DECIMAL64;

    /**
     * The skills that change an attempt.
     *
     * @param scienceOne one of the invention's two science skills, which raise its chance
     * @param scienceTwo the other
     * @param encryption the invention's encryption skill, which raises its chance
     * @param advancedIndustry shortens copying and invention, 3% a level
     * @param science the Science skill, which shortens copying, 5% a level (its {@code copySpeedBonus})
     */
    public record Skills(int scienceOne, int scienceTwo, int encryption, int advancedIndustry, int science) {

        /** Every skill at V, which an analysis assumes until a character's skills are read (the developer, 2026-12-02). */
        public static final Skills ALL_FIVE = new Skills(5, 5, 5, 5, 5);

        public Skills {
            for (int level : new int[] {scienceOne, scienceTwo, encryption, advancedIndustry, science}) {
                if (level < 0 || level > 5) {
                    throw new IllegalArgumentException("A skill level is from 0 to 5, was " + level);
                }
            }
        }
    }

    /**
     * Where the jobs are done and by whom.
     *
     * @param copying the facility's terms for copying
     * @param invention the facility's terms for invention
     */
    public record Terms(FacilityTerms copying, FacilityTerms invention, Skills skills) {
    }

    /** How the Tech I copy an attempt uses is had. */
    public sealed interface TechOneCopy {

        /** Copied from an original that costs nothing to use: NPCs sell it. */
        record Copied() implements TechOneCopy {
        }

        /** Bought from contracts, at this price per run. */
        record Bought(BigDecimal perRun) implements TechOneCopy {
        }
    }

    private final Function<TypeId, Optional<Recipe>> recipesOfBlueprints;
    private final Function<TypeId, Optional<BigDecimal>> prices;
    private final Function<TypeId, Optional<BigDecimal>> adjustedPrices;
    private final Function<TypeId, Optional<TechOneCopy>> techOneCopies;

    /**
     * @param recipesOfBlueprints the manufacturing recipe of a blueprint, for the estimated item values
     * @param prices the price of a datacore or a decryptor
     * @param adjustedPrices ESI's adjusted prices
     * @param techOneCopies how a copy of a Tech I blueprint is had, empty when it cannot be
     */
    public InventionCosting(
            Function<TypeId, Optional<Recipe>> recipesOfBlueprints, Function<TypeId, Optional<BigDecimal>> prices,
            Function<TypeId, Optional<BigDecimal>> adjustedPrices, Function<TypeId, Optional<TechOneCopy>> techOneCopies) {
        this.recipesOfBlueprints = recipesOfBlueprints;
        this.prices = prices;
        this.adjustedPrices = adjustedPrices;
        this.techOneCopies = techOneCopies;
    }

    /**
     * The copy for no decryptor and for each of these, in that order, each from the source that makes a run cheapest (a
     * priced source before an unpriced one). A source whose Tech I copy cannot be had is left out, so the list is empty
     * when none can. An option nothing prices is kept, so that what has no price can be named.
     */
    public List<InventedCopy> options(InventionRecipe recipe, List<Decryptor> decryptors, Terms terms) {
        var choices = new ArrayList<Decryptor>();
        choices.add(null);
        choices.addAll(decryptors);
        var result = new ArrayList<InventedCopy>();
        for (var decryptor : choices) {
            recipe.sources().stream()
                    .flatMap(source -> cost(recipe, source, Optional.ofNullable(decryptor), terms).stream())
                    .min(CHEAPEST)
                    .ifPresent(result::add);
        }
        return result;
    }

    /** A priced copy before an unpriced one, then the cheapest run. */
    private static final Comparator<InventedCopy> CHEAPEST = Comparator
            .comparing((InventedCopy copy) -> !copy.priced())
            .thenComparing(copy -> copy.priced() ? copy.perRun() : BigDecimal.ZERO);

    /** One source with one decryptor or none. Empty when the source's Tech I copy cannot be had. */
    public Optional<InventedCopy> cost(
            InventionRecipe recipe, InventionRecipe.Source source, Optional<Decryptor> decryptor, Terms terms) {
        var techOne = techOneCopies.apply(source.blueprint());
        if (techOne.isEmpty()) {
            return Optional.empty();
        }
        var skills = terms.skills();
        var chance = source.chance()
                .multiply(BigDecimal.ONE
                        .add(BigDecimal.valueOf(skills.scienceOne() + skills.scienceTwo()).divide(BigDecimal.valueOf(30), PRECISION))
                        .add(BigDecimal.valueOf(skills.encryption()).divide(BigDecimal.valueOf(40), PRECISION)))
                .multiply(decryptor.map(Decryptor::chanceMultiplier).orElse(BigDecimal.ONE), PRECISION);

        var unpriced = new ArrayList<TypeId>();
        var datacores = BigDecimal.ZERO;
        for (RecipeMaterial datacore : source.datacores()) {
            var price = prices.apply(datacore.material());
            if (price.isEmpty()) {
                unpriced.add(datacore.material());
            } else {
                datacores = datacores.add(price.get().multiply(BigDecimal.valueOf(datacore.quantity())));
            }
        }
        var decryptorCost = BigDecimal.ZERO;
        if (decryptor.isPresent()) {
            var price = prices.apply(decryptor.get().type());
            if (price.isEmpty()) {
                unpriced.add(decryptor.get().type());
            } else {
                decryptorCost = price.get();
            }
        }

        var product = recipesOfBlueprints.apply(recipe.blueprint()).orElseThrow();
        var invention = JobCosting.installCostLines(jobCostBase(product), terms.invention());
        var inventionSeconds = seconds(source.inventionSeconds(), terms.invention(), skills, BigDecimal.ONE);

        InstallCostBreakdown copying = null;
        long copyingSeconds = 0;
        BigDecimal techOneCopy;
        if (techOne.get() instanceof TechOneCopy.Bought bought) {
            techOneCopy = bought.perRun();
        } else {
            var techOneProduct = recipesOfBlueprints.apply(source.blueprint()).orElseThrow();
            copying = JobCosting.installCostLines(jobCostBase(techOneProduct), terms.copying());
            copyingSeconds = seconds(source.copyingSeconds(), terms.copying(), skills,
                    share(BigDecimal.valueOf(5L * skills.science())));
            techOneCopy = copying.total();
        }
        int runs = source.runs() + decryptor.map(Decryptor::runs).orElse(0);
        int me = BASE_ME + decryptor.map(Decryptor::me).orElse(0);
        int te = BASE_TE + decryptor.map(Decryptor::te).orElse(0);
        return Optional.of(new InventedCopy(source.blueprint(), decryptor.orElse(null), chance, runs, me, te,
                unpriced.isEmpty() ? datacores : null, unpriced.isEmpty() ? decryptorCost : null, techOneCopy,
                techOne.get() instanceof TechOneCopy.Bought, copying, invention, copyingSeconds, inventionSeconds,
                unpriced));
    }

    /** 2% of one run's estimated item value. */
    private BigDecimal jobCostBase(Recipe recipe) {
        return JobCosting.estimatedItemValue(recipe, 1, adjustedPrices).multiply(JOB_COST_BASE);
    }

    /**
     * The SDE's seconds less the structure's and rigs' bonuses, Advanced Industry and any other share left by a skill,
     * rounded to the nearest second.
     */
    private static long seconds(int baseSeconds, FacilityTerms facility, Skills skills, BigDecimal otherShare) {
        return BigDecimal.valueOf(baseSeconds)
                .multiply(share(facility.structureTimePercent()))
                .multiply(share(facility.rigTimePercent()))
                .multiply(share(BigDecimal.valueOf(3L * skills.advancedIndustry())))
                .multiply(otherShare)
                .setScale(0, RoundingMode.HALF_UP).longValueExact();
    }

    private static BigDecimal share(BigDecimal percent) {
        return BigDecimal.valueOf(100).subtract(percent).movePointLeft(2);
    }
}
