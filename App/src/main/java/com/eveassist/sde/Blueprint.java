package com.eveassist.sde;

/**
 * The manufacturing blueprint of a product.
 *
 * @param soldByNpcs whether the SDE lists it among what an NPC corporation trades, so that an original can be bought.
 *                   Having a place in the market tree does not say so: many blueprints have one and are not sold
 */
public record Blueprint(TypeId type, boolean soldByNpcs) {
}
