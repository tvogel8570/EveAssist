package com.eveassist.inventory;

import com.eveassist.sde.TypeId;

/**
 * Where the account's characters and corporations hold some of an item.
 *
 * @param corporation       whether the holder is a corporation
 * @param placeName         the station, structure or system, or null when it is not known
 * @param containerItemId   the container or ship it is in, or null when it is loose
 * @param containerName     the name a player gave that container or ship, or null
 * @param containerTypeName what kind of container or ship it is, or null when it is loose
 * @param held              how it is held, as the Inventory page tells them apart, such as HANGAR or IN_CONTAINER
 * @param divisionName      the corporation hangar division's name, or null outside one or when not named
 */
public record Holding(TypeId type, String holderName, boolean corporation, String placeName, Long containerItemId,
        String containerName, String containerTypeName, String held, String divisionName, long quantity) {
}
