package com.eveassist.sde;

/**
 * A product a manufacturing blueprint makes that is sold on the market.
 *
 * @param marketGroup the branch of the market tree it is listed in
 */
public record MarketProduct(TypeId type, int marketGroup, TechLevel techLevel, ProductClass productClass) {
}
