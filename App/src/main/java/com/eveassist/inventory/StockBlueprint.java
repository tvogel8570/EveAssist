package com.eveassist.inventory;

import com.eveassist.sde.TypeId;

/**
 * A blueprint one of the account's characters or corporations holds.
 *
 * @param original      a blueprint original, which has no limit on its runs
 * @param runs          the runs left on a copy
 * @param locationId    what it is directly in: a container's item id, or a station or office id
 * @param containerName the name a player gave the container it is in, or null
 * @param divisionName  the corporation hangar division's name, or null outside one or when not named
 */
public record StockBlueprint(TypeId type, boolean original, int runs, int me, int te, long locationId, String holderName,
        String placeName, String containerName, String divisionName) {
}
