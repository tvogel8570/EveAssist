package com.eveassist.sde;

import java.util.List;

/**
 * A planetary industry recipe: what one cycle of a facility makes, and what it takes.
 *
 * @param id           the schematic's id, which a colony's factory names
 * @param cycleSeconds how long one cycle runs
 */
public record PlanetarySchematic(int id, TypeId output, long quantity, int cycleSeconds, List<RecipeMaterial> inputs) {

    public PlanetarySchematic {
        inputs = List.copyOf(inputs);
    }
}
