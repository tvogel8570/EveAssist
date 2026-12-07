package com.eveassist.sde;

/**
 * What industry needs to know of an item a blueprint makes, whether or not the market sells it.
 *
 * @param invented whether an invention job makes the item's blueprint, which only a Tech II item's can be
 */
public record ProductKind(TechLevel techLevel, ProductClass productClass, boolean invented) {
}
