package com.eveassist.industry.internal.project.progress.domain;

import com.eveassist.sde.TypeId;
import java.util.List;
import org.jmolecules.ddd.annotation.ValueObject;

/**
 * The blueprint runs one item still to be built takes.
 *
 * @param runsNeeded the runs that make what is missing
 * @param runsHeld   the runs on the copies held, not counting an original
 * @param original   an original is held, which covers any number of runs
 * @param runsShort  the runs that no held blueprint covers
 * @param projectMe  the material efficiency the project works the materials out with
 * @param held       the blueprints that count
 */
@ValueObject
public record BlueprintLine(TypeId type, long runsNeeded, long runsHeld, boolean original, long runsShort, int projectMe,
        List<HeldBlueprint> held) {

    public BlueprintLine {
        held = List.copyOf(held);
    }
}
