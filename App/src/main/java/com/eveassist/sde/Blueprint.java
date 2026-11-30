package com.eveassist.sde;

/**
 * The manufacturing blueprint of a product.
 *
 * @param soldOnMarket whether it has a place in the market tree, which an original sold by NPCs has. That is only a sign
 *                     of whether it can be bought
 */
public record Blueprint(TypeId type, boolean soldOnMarket) {
}
