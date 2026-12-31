package com.eveassist.inventory;

import java.time.Instant;

/**
 * An assembled container one of the account's corporations owns, as last read from ESI.
 *
 * @param eveCorporationId the corporation that owns it
 * @param itemId           its item id, which a repackaged and reassembled container does not keep
 * @param name             the name a player gave it, or null
 * @param placeId          the station, structure or solar system it is at
 * @param placeName        that place's name, or null when none of the account's characters has learned it
 * @param solarSystemId    the system of the place, or null when the place is not known
 * @param divisionName     the corporation's name for the hangar division, or null outside one or when not named
 * @param dataAt           when ESI made the copy of the assets this is from, or null when not known
 */
public record StockContainer(long eveCorporationId, String corporationName, long itemId, int typeId, String typeName,
        String name, long placeId, String placeName, Integer solarSystemId, Integer division, String divisionName,
        Instant dataAt) {
}
