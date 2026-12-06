package com.eveassist.industry.internal.costing.domain;

import org.jmolecules.ddd.annotation.ValueObject;

/** What a facility gives one job of an item: its terms, or why it has none. */
@ValueObject
public sealed interface FacilityAnswer {

    record Terms(FacilityTerms terms) implements FacilityAnswer {
    }

    /** The facility has no cost index for the activity: a gap, the job has no cost. */
    record MissingIndex() implements FacilityAnswer {
    }

    /** None of the facility's services runs the activity: the job has no cost there. */
    record NotOffered() implements FacilityAnswer {
    }
}
