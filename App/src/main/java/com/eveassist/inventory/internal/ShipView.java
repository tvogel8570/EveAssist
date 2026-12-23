package com.eveassist.inventory.internal;

import java.util.List;
import java.util.Map;

/**
 * The page for one assembled ship.
 *
 * @param name       the name the player gave it, or else its type
 * @param place      where it is
 * @param held       how it is held, worded
 * @param fetchedAt  when the assets were fetched, in UTC, empty when not known
 * @param holdTitles the wording of each hold, by its flag
 * @param carrier    the ship that carries this one, or null
 */
public record ShipView(String name, String typeName, String groupName, String holder, String place,
        boolean placeUnknown, String held, String fetchedAt, List<ShipLayout.Rack> racks, List<ShipLayout.Hold> holds,
        boolean slotsUnknown, Map<String, String> holdTitles, Carrier carrier) {

    /** @param hold the wording of the hold of the carrier that this ship is in */
    public record Carrier(long itemId, String name, String hold) {
    }
}
