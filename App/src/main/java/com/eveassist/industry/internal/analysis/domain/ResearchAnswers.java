package com.eveassist.industry.internal.analysis.domain;

import com.eveassist.sde.TypeId;
import java.util.function.Function;

/**
 * What the analysis's research facility gives the copying and invention jobs of invented items.
 *
 * @param copying its answer for copying a Tech I blueprint, by the Tech I product
 * @param invention its answer for inventing a Tech II blueprint, by the Tech II product
 */
public record ResearchAnswers(Function<TypeId, FacilityAnswer> copying, Function<TypeId, FacilityAnswer> invention) {
}
