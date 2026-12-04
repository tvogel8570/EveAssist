package com.eveassist.industry.internal.analysis.domain;

import com.eveassist.sde.ProductClass;
import com.eveassist.sde.ProductKind;
import com.eveassist.sde.TechLevel;

/** The ME, TE and number of runs an analysis costs each kind of item with (agreed with the developer, 2026-11-26). */
public final class ItemRules {

    private ItemRules() {
    }

    /** Material and time efficiency of the blueprint, in percent. */
    public record Efficiency(int me, int te) {
    }

    public static Efficiency efficiency(ProductKind kind) {
        if (kind.productClass() == ProductClass.CAPITAL_SHIP) {
            return new Efficiency(8, 8);
        }
        if (kind.productClass() == ProductClass.CAPITAL_PART) {
            return new Efficiency(10, 10);
        }
        return kind.techLevel() == TechLevel.TWO ? new Efficiency(2, 4) : new Efficiency(10, 20);
    }

    /**
     * The efficiency with a given blueprint offer: a copy from contracts is costed as it is priced, at ME 0 / TE 0, the
     * copies offered being nearly all unresearched (the developer, 2026-11-26).
     */
    public static Efficiency efficiency(ProductKind kind, BlueprintOffer offer) {
        return offer.fromContracts() ? new Efficiency(0, 0) : efficiency(kind);
    }

    /** The runs a ranked item is costed for: 1 of a capital ship or a structure, 10 of anything else. */
    public static int runs(ProductKind kind) {
        return kind.productClass() == ProductClass.CAPITAL_SHIP || kind.productClass() == ProductClass.STRUCTURE ? 1 : 10;
    }

    /**
     * Whether the blueprint is had from NPCs or contracts, and so is costed by {@link BlueprintOffer}: a level one item's,
     * and a Tech II one's that cannot be invented, such as a Polarized weapon's (the developer, 2026-12-02).
     */
    public static boolean fromNpcsOrContracts(ProductKind kind) {
        return kind.techLevel() == TechLevel.ONE || kind.techLevel() == TechLevel.TWO && !kind.invented();
    }

    /** Whether the item is ranked: tier three is not costed yet. An invented item is, from the copies the user invents. */
    public static boolean ranked(ProductKind kind) {
        return fromNpcsOrContracts(kind) || kind.invented();
    }

    /**
     * Whether the item can be built as a part: from its blueprint, or from invented copies when its blueprint is invented
     * (step 5). A tier three blueprint has a cost that is not worked out yet, so such a part is bought. A capital part is
     * built from an original at either level.
     */
    public static boolean buildableAsPart(ProductKind kind) {
        return fromNpcsOrContracts(kind) || kind.invented() || kind.productClass() == ProductClass.CAPITAL_PART;
    }
}
