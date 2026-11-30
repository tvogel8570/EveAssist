package com.eveassist.market;

import com.eveassist.sde.TypeId;
import java.time.Instant;
import java.util.Map;

/**
 * @param quotes the price of each item asked for that has one
 * @param asOf when the book the snapshot comes from was last confirmed current, or null while there is no snapshot at all
 */
public record SnapshotQuotes(Map<TypeId, SnapshotQuote> quotes, Instant asOf) {

    public SnapshotQuotes {
        quotes = Map.copyOf(quotes);
    }
}
