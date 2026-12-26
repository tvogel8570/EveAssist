package com.eveassist.sde;

import java.util.Set;

/** A kind of planet that has extractors, and the raw resources they can take from it. */
public record PlanetType(TypeId id, String name, Set<TypeId> resources) {

    public PlanetType {
        resources = Set.copyOf(resources);
    }
}
