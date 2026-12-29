package com.eveassist.esi;

import java.time.Instant;
import java.util.List;

/**
 * A building of a colony. A factory has a schematic, and an extractor an {@code extractor}; anything else has neither. The
 * times are null where ESI sends none, such as for an extractor that was never started.
 */
public record ColonyPin(long pinId, int typeId, Integer schematicId, Instant lastCycleStart, Instant installTime,
        Instant expiryTime, Extractor extractor, List<Content> contents) {

    /** Units of one type that a building holds. */
    public record Content(int typeId, long amount) {
    }

    /** The program of an extractor. {@code cycleTime} is in seconds. */
    public record Extractor(Integer productTypeId, Integer cycleTime, Integer qtyPerCycle, List<Head> heads,
            Double headRadius) {
    }

    /** Where one extractor head is on the planet, in ESI's own coordinates. */
    public record Head(int headId, double latitude, double longitude) {
    }
}
