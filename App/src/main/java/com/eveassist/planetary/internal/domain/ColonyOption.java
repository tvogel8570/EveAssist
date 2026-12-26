package com.eveassist.planetary.internal.domain;

import com.eveassist.sde.TypeId;
import java.math.BigDecimal;
import java.util.Set;
import org.jmolecules.ddd.annotation.ValueObject;

/**
 * A colony that could be put on a planet.
 *
 * @param resources the raw resources it extracts
 * @param value what one such colony earns
 */
@ValueObject
public record ColonyOption(TypeId product, String name, Set<TypeId> resources, BigDecimal value) {

    public ColonyOption {
        resources = Set.copyOf(resources);
    }
}
