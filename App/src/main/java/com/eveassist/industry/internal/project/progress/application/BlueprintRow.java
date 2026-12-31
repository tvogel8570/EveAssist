package com.eveassist.industry.internal.project.progress.application;

import com.eveassist.industry.internal.project.progress.domain.BlueprintLine;
import com.eveassist.industry.internal.project.progress.domain.HeldBlueprint;
import java.util.List;

/**
 * One item of the Blueprints section.
 *
 * @param invented  whether what is short is to be invented, and otherwise to be copied or bought
 * @param held      the blueprints that count, those alike together
 * @param elsewhere while runs are short, the blueprints for it outside the project's containers
 */
public record BlueprintRow(BlueprintLine line, String name, boolean invented, List<Same> held, List<Elsewhere> elsewhere) {

    /** Blueprints alike in all that is shown. */
    public record Same(HeldBlueprint blueprint, long count) {
    }

    /**
     * @param usedBy the name of the other live project whose container they are in, or null
     */
    public record Elsewhere(HeldBlueprint blueprint, String holderName, String placeName, String containerName,
            String divisionName, String usedBy, long count) {
    }
}
