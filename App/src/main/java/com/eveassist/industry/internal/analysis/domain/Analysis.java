package com.eveassist.industry.internal.analysis.domain;

import com.eveassist.industry.AnalysisId;
import java.util.Set;
import org.jmolecules.ddd.annotation.ValueObject;

/**
 * A named analysis: which branches of the market tree it ranks, and how.
 *
 * @param version rises with every change of the settings or branches, so that a result can be told to be older
 * @param filters which of the result is listed, which is not part of what is run
 */
@ValueObject
public record Analysis(
        AnalysisId id, String name, long version, AnalysisSettings settings, Set<Integer> branches, ResultFilters filters) {

    public Analysis {
        branches = Set.copyOf(branches);
    }
}
