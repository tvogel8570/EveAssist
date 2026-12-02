package com.eveassist.sde;

import java.util.List;

/**
 * How the blueprint of a Tech II product is invented: one source for each Tech I blueprint it can be invented from.
 * Most have one source; a few have two or three (7 of 1,048 on 2026-12-02), and the cheapest is the one to use.
 *
 * @param product the Tech II item
 * @param blueprint the Tech II blueprint an invention makes
 */
public record InventionRecipe(TypeId product, TypeId blueprint, List<Source> sources) {

    public InventionRecipe {
        sources = List.copyOf(sources);
        if (sources.isEmpty()) {
            throw new IllegalArgumentException("An invention recipe has at least one source");
        }
    }

    /**
     * One Tech I blueprint the Tech II blueprint can be invented from, and what an attempt with it takes.
     *
     * @param blueprint the Tech I blueprint, whose copy an attempt uses one run of
     * @param datacores what an attempt uses up, whatever its outcome
     * @param chance the base chance of success, before skills and a decryptor (0.30 for 30%)
     * @param runs the runs of the copy a success makes, before a decryptor
     * @param inventionSeconds how long one attempt takes, before any bonus
     * @param copyingSeconds how long copying one run of the Tech I blueprint takes, before any bonus
     */
    public record Source(TypeId blueprint, List<RecipeMaterial> datacores, java.math.BigDecimal chance, int runs,
                         int inventionSeconds, int copyingSeconds) {

        public Source {
            datacores = List.copyOf(datacores);
        }
    }
}
