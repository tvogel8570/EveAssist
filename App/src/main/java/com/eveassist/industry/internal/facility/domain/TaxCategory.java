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

    /** What kind of reaction a product is made by, which picks its tax: the SDE's reaction target filters say. */
    public enum ReactionKind {
        BIOCHEMICAL, HYBRID, COMPOSITE
    }

    /** What kind of manufacturing job a product needs, which picks its tax. */
    public enum ManufacturingClass {
        ORDINARY, CAPITAL, SUPER_CAPITAL
    }

    /**
     * The category a job is taxed under. Which products are capitals and super capitals for the tax has not been read in
     * the game: a capital is what EveAssist counts as a capital ship, freighters and jump freighters included, and a super
     * capital a Titan or a Supercarrier, which the developer confirmed to their knowledge (2026-12-03). Copying is taken to
     * be under Research.
     *
     * @param manufacturing the product's class, for a manufacturing job
     * @param reaction the product's kind, for a reaction
     */
    public static TaxCategory of(com.eveassist.sde.IndustryActivity activity, ManufacturingClass manufacturing,
            ReactionKind reaction) {
        return switch (activity) {
            case MANUFACTURING -> switch (manufacturing) {
                case ORDINARY -> MANUFACTURING;
                case CAPITAL -> MANUFACTURING_CAPITALS;
                case SUPER_CAPITAL -> MANUFACTURING_SUPER_CAPITALS;
            };
            case RESEARCH_MATERIAL, RESEARCH_TIME, COPYING -> RESEARCH;
            case INVENTION -> INVENTION;
            case REACTION -> switch (reaction) {
                case BIOCHEMICAL -> BIOCHEMICAL_REACTIONS;
                case HYBRID -> HYBRID_REACTIONS;
                case COMPOSITE -> COMPOSITE_REACTIONS;
            };
        };
    }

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
