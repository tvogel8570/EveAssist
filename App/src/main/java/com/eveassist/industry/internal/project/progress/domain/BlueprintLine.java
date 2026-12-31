package com.eveassist.industry.internal.project.progress.domain;

import com.eveassist.sde.TypeId;
import java.util.List;
import org.jmolecules.ddd.annotation.ValueObject;

/**
 * The blueprint runs one item's blueprint is needed for: to make what is missing, and to invent other items from it.
 *
 * @param runsToBuild      the runs that make what is missing of this item
 * @param runsToInventFrom the runs that invention attempts take, one for each attempt
 * @param runsNeeded       both together
 * @param runsHeld         the runs on the copies held, not counting an original
 * @param original         an original is held, which covers any number of runs
 * @param runsShort        the runs that no held blueprint covers
 * @param attempts         for an invented item short of runs, the invention attempts expected to give them, and otherwise 0.
 *                         An average, so bad luck takes more
 * @param projectMe        the material efficiency the project works the materials out with, or null when nothing is made
 * @param held             the blueprints that count
 */
@ValueObject
public record BlueprintLine(TypeId type, long runsToBuild, long runsToInventFrom, long runsNeeded, long runsHeld,
        boolean original, long runsShort, long attempts, Integer projectMe, List<HeldBlueprint> held) {

    public BlueprintLine {
        held = List.copyOf(held);
    }
}
