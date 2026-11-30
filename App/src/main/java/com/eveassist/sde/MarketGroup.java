package com.eveassist.sde;

/**
 * A branch of the game's market tree.
 *
 * @param parent the branch it is in, or null for one at the top
 */
public record MarketGroup(int id, Integer parent, String name) {
}
