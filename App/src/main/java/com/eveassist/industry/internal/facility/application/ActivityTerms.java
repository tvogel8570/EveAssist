package com.eveassist.industry.internal.facility.application;

import com.eveassist.industry.internal.costing.domain.FacilityTerms;
import com.eveassist.sde.IndustryActivity;

/** What a facility gives a job of one activity: its terms, or that its cost index for the activity is missing. */
public sealed interface ActivityTerms {

    record Ready(FacilityTerms terms) implements ActivityTerms {
    }

    /** A gap: the job cannot be costed there, and says which index is missing, as for an unpriced material. */
    record MissingIndex(IndustryActivity activity) implements ActivityTerms {
    }

    /**
     * The facility does not run the job: none of its services enables the activity (for a reaction, of the product's kind).
     * The job has no cost, and says so, rather than being costed as the game previews it with a 0% index (reading N2).
     */
    record NotOffered(IndustryActivity activity) implements ActivityTerms {
    }
}
