package com.eveassist.industry.internal.analysis.application;

public class AnalysisAlreadyRunningException extends RuntimeException {

    public AnalysisAlreadyRunningException() {
        super("This analysis is already running");
    }
}
