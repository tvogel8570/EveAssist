package com.eveassist.industry.internal.analysis.application;

public class InvalidAnalysisNameException extends RuntimeException {

    public InvalidAnalysisNameException() {
        super("An analysis needs a name of at most 100 characters");
    }
}
