package com.eveassist.industry.internal.facility.domain;

import java.util.Locale;
import java.util.Optional;

/**
 * The tax categories of the game's structure profiles, in its order: an owner sets a rate for each, per access list, and the
 * user types the one that applies to them (the developer's screenshot of a profile, 2026-12-02). ME and TE research are
 * under Research, and copying is taken to be too, which has not been read.
 */
public enum TaxCategory {
    BIOCHEMICAL_REACTIONS, HYBRID_REACTIONS, COMPOSITE_REACTIONS, MANUFACTURING, MANUFACTURING_CAPITALS,
    MANUFACTURING_SUPER_CAPITALS, RESEARCH, INVENTION;

    /** The name the database uses: lower case, such as {@code manufacturing_capitals}. */
    public String key() {
        return name().toLowerCase(Locale.ROOT);
    }

    public static Optional<TaxCategory> ofKey(String key) {
        for (var category : values()) {
            if (category.key().equals(key)) {
                return Optional.of(category);
            }
        }
        return Optional.empty();
    }
}
