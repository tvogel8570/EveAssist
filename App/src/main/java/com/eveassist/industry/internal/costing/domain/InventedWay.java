package com.eveassist.industry.internal.costing.domain;

import com.eveassist.sde.InventionRecipe;
import com.eveassist.sde.RecipeMaterial;
import com.eveassist.sde.TypeId;
import java.math.RoundingMode;
import java.util.ArrayList;
import java.util.List;
import org.jmolecules.ddd.annotation.ValueObject;

/**
 * How a plan builds an item from invented copies (decision P1 of documentation/architecture/invention-in-plans-and-projects.md):
 * at the copy's ME and TE, in jobs of at most one copy's runs, from whole attempts, each of which buys what it uses.
 *
 * @param copy the invented copy, from one source and one decryptor or none
 * @param perAttempt what one attempt uses that the plan buys: the source's datacores, the decryptor, and one run of the Tech I
 *        copy when it is bought from contracts (a copy made from an original NPCs sell costs a plan nothing, as a plan has no fees)
 */
@ValueObject
public record InventedWay(InventedCopy copy, List<RecipeMaterial> perAttempt) {

    public InventedWay {
        perAttempt = List.copyOf(perAttempt);
    }

    /** The way of building from this copy of that recipe. */
    public static InventedWay of(InventionRecipe recipe, InventedCopy copy) {
        var source = recipe.sources().stream().filter(candidate -> candidate.blueprint().equals(copy.source())).findFirst()
                .orElseThrow(() -> new IllegalArgumentException("The copy's source is not one of the recipe's"));
        var uses = new ArrayList<>(source.datacores());
        if (copy.decryptor() != null) {
            uses.add(new RecipeMaterial(copy.decryptor().type(), 1));
        }
        if (copy.techOneCopyBought()) {
            uses.add(new RecipeMaterial(copy.source(), 1));
        }
        return new InventedWay(copy, uses);
    }

    /** The manufacturing job's terms: the copy's ME and TE, with no facility and no skills, as everything in a plan. */
    public JobTerms terms() {
        return new JobTerms(copy.me(), copy.te(), FacilityTerms.NONE, BuilderTerms.NONE);
    }

    /** The whole attempts that are expected to give copies of that many runs: the expectation, rounded up. */
    public long attempts(long runs) {
        return copy.attemptsFor(runs).setScale(0, RoundingMode.CEILING).longValueExact();
    }

    /** The copies that many runs are built from, each a job. */
    public long copies(long runs) {
        return Math.ceilDiv(runs, copy.runs());
    }

    /** The decryptor used, or null for none. */
    public TypeId decryptor() {
        return copy.decryptor() == null ? null : copy.decryptor().type();
    }
}
