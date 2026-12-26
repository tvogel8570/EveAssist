package com.eveassist.sde;

import java.math.BigDecimal;

/**
 * Something planetary industry extracts or makes.
 *
 * @param tier 0 for a raw resource, 1 to 4 for the processed commodities
 * @param customsValue the ISK a unit counts as when a customs office works out its tax, which is not its market price
 */
public record PlanetaryCommodity(TypeId type, int tier, BigDecimal customsValue) {
}
