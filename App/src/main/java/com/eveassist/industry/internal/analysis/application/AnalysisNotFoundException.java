package com.eveassist.industry.internal.analysis.application;

public class AnalysisNotFoundException extends RuntimeException {

    public AnalysisNotFoundException() {
        super("No such analysis");
    }
}
