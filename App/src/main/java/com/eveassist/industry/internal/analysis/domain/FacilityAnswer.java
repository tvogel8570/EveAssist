package com.eveassist.industry.internal.analysis.domain;

import com.eveassist.industry.internal.costing.domain.FacilityTerms;
import org.jmolecules.ddd.annotation.ValueObject;

/** What the analysis's facility gives the manufacturing job of one item. */
@ValueObject
public sealed interface FacilityAnswer {

    record Terms(FacilityTerms terms) implements FacilityAnswer {
    }

    /** The facility has no manufacturing cost index: a gap, the item has no cost. */
    record MissingIndex() implements FacilityAnswer {
    }

    /** None of the facility's services builds the item: it has no cost there. */
    record NotOffered() implements FacilityAnswer {
    }
}
