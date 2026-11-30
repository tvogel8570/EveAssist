package com.eveassist.sde;

/** What industry needs to know of an item a blueprint makes, whether or not the market sells it. */
public record ProductKind(TechLevel techLevel, ProductClass productClass) {
}
