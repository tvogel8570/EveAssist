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
     * The efficiency with a given blueprint offer: a copy from a contract is costed as it was priced, at ME 0 / TE 0, the
     * copies offered being nearly all unresearched (the developer, 2026-11-26).
     */
    public static Efficiency efficiency(ProductKind kind, BlueprintOffer.Source source) {
        return source == BlueprintOffer.Source.CONTRACT ? new Efficiency(0, 0) : efficiency(kind);
    }

    /** The runs a ranked item is costed for: 1 of a capital ship or a structure, 10 of anything else. */
    public static int runs(ProductKind kind) {
        return kind.productClass() == ProductClass.CAPITAL_SHIP || kind.productClass() == ProductClass.STRUCTURE ? 1 : 10;
    }

    /** Whether the item is ranked: invention and tech III are not built, so level one only for now. */
    public static boolean ranked(ProductKind kind) {
        return kind.techLevel() == TechLevel.ONE;
    }

    /**
     * Whether the item can be built as a part. An invented or tier three blueprint has a cost that is not worked out yet,
     * so such a part is bought. A capital part is built from an original at either level.
     */
    public static boolean buildableAsPart(ProductKind kind) {
        return kind.techLevel() == TechLevel.ONE || kind.productClass() == ProductClass.CAPITAL_PART;
    }
}
