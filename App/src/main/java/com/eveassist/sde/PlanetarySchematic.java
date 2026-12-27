package com.eveassist.sde;

import java.util.List;

/**
 * A planetary industry recipe: what one cycle of a facility makes, and what it takes.
 *
 * @param cycleSeconds how long one cycle runs
 */
public record PlanetarySchematic(TypeId output, long quantity, int cycleSeconds, List<RecipeMaterial> inputs) {

    public PlanetarySchematic {
        inputs = List.copyOf(inputs);
    }
}
