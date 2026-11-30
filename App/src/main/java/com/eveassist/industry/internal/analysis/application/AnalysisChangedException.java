package com.eveassist.industry.internal.analysis.application;

/** The analysis was changed since the caller read it, so nothing was written. */
public class AnalysisChangedException extends RuntimeException {

    public AnalysisChangedException() {
        super("The analysis has changed since it was read");
    }
}
