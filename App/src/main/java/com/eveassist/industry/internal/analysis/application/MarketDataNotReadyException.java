package com.eveassist.industry.internal.analysis.application;

/** There is no price snapshot yet, because the order book has not been loaded. */
public class MarketDataNotReadyException extends RuntimeException {

    public MarketDataNotReadyException() {
        super("Market data is still being collected");
    }
}
