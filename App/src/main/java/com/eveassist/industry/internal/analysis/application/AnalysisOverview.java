package com.eveassist.industry.internal.analysis.application;

import com.eveassist.industry.internal.analysis.domain.Analysis;

/**
 * An analysis with its last run.
 *
 * @param lastRun null when it has never been run
 */
public record AnalysisOverview(Analysis analysis, RunInfo lastRun, boolean facilityChanged) {

    /** Whether the stored result was worked out with other settings, groups or facility values than the analysis has now. */
    public boolean resultOutOfDate() {
        return lastRun != null && (lastRun.version() != analysis.version() || facilityChanged
                || lastRun.withFacility() && analysis.settings().facility() == null);
    }
}
