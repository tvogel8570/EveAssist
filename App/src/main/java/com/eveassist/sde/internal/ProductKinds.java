package com.eveassist.sde.internal;

import com.eveassist.sde.ProductClass;
import com.eveassist.sde.TechLevel;
import java.util.Set;

/**
 * Tells a product's tech level and class from the SDE's ids. Ids and not names, since names are changed more readily.
 * The SDE has no mark for a capital ship, so its groups are listed here.
 */
final class ProductKinds {

    /**
     * Titan, Dreadnought, Freighter, Carrier, Supercarrier, Capital Industrial Ship, Jump Freighter, Force Auxiliary,
     * Lancer Dreadnought and Command Carrier. Not the Industrial Command Ship (the Orca and the Porpoise).
     */
    private static final Set<Integer> CAPITAL_SHIP_GROUPS = Set.of(30, 485, 513, 547, 659, 883, 902, 1538, 4594, 5120);
    /** Capital Construction Components and Advanced Capital Construction Components. */
    private static final Set<Integer> CAPITAL_PART_GROUPS = Set.of(873, 913);
    /**
     * The 12 Polarized weapons. The SDE does not mark them: they are in the ordinary weapon groups. Their blueprints come
     * only from Sleeper Caches, so a new one has to be added here.
     */
    private static final Set<Integer> POLARIZED_WEAPONS =
            Set.of(34272, 34274, 34276, 34278, 34280, 34282, 34284, 34286, 34288, 34290, 34292, 34294);
    private static final int STRUCTURE_CATEGORY = 65;
    /** Tech II, and Structure Tech II. */
    private static final Set<Integer> TECH_TWO = Set.of(2, 53);
    private static final int TECH_THREE = 14;

    private ProductKinds() {
    }

    /** @param metaGroup the item's meta group, or null where the SDE gives none */
    static TechLevel techLevel(Integer metaGroup) {
        if (metaGroup == null) {
            return TechLevel.ONE;
        }
        if (TECH_TWO.contains(metaGroup)) {
            return TechLevel.TWO;
        }
        return metaGroup == TECH_THREE ? TechLevel.THREE : TechLevel.ONE;
    }

    static ProductClass productClass(int type, int group, int category) {
        if (POLARIZED_WEAPONS.contains(type)) {
            return ProductClass.POLARIZED_WEAPON;
        }
        if (CAPITAL_SHIP_GROUPS.contains(group)) {
            return ProductClass.CAPITAL_SHIP;
        }
        if (CAPITAL_PART_GROUPS.contains(group)) {
            return ProductClass.CAPITAL_PART;
        }
        return category == STRUCTURE_CATEGORY ? ProductClass.STRUCTURE : ProductClass.OTHER;
    }
}
