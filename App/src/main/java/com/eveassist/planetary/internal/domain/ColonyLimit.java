package com.eveassist.planetary.internal.domain;

import org.jmolecules.ddd.annotation.ValueObject;

/** How many colonies on one planet may do the same thing, because they would be taking from each other. */
@ValueObject
public record ColonyLimit(Rule rule, int max) {

    public static final int LARGEST = 10;
    public static final ColonyLimit DEFAULT = new ColonyLimit(Rule.PER_PRODUCT, 5);
    /** For comparing with what a limit costs. */
    public static final ColonyLimit UNLIMITED = new ColonyLimit(Rule.NONE, LARGEST);

    public enum Rule {
        /** At most {@code max} colonies on a planet make the same product. */
        PER_PRODUCT,
        /** At most {@code max} colonies on a planet extract the same raw resource. */
        PER_RESOURCE,
        NONE
    }

    public ColonyLimit {
        if (rule == null || max < 1 || max > LARGEST) {
            throw new IllegalArgumentException("A limit has a rule and is from 1 to " + LARGEST);
        }
    }
}
