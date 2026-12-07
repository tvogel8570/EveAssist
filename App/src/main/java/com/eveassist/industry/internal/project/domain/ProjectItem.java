package com.eveassist.industry.internal.project.domain;

import com.eveassist.industry.FacilityId;
import com.eveassist.industry.internal.costing.domain.Costing;
import com.eveassist.industry.internal.costing.domain.InventionCosting;
import com.eveassist.industry.internal.costing.domain.SplitPolicy;
import com.eveassist.sde.TypeId;
import java.math.BigDecimal;
import org.jmolecules.ddd.annotation.ValueObject;

/**
 * How one built item is made in a project.
 *
 * @param type the item
 * @param source where its blueprint comes from. Typed is the first form, owned blueprints come with the inventory
 * @param me the typed blueprint's material efficiency, 0 to 10
 * @param te the typed blueprint's time efficiency, 0 to 20
 * @param blueprintCostPerRun the price per run of a bought copy, or the depreciation of an original (0 for none)
 * @param facility the facility the item is built in, or null for the project's default
 * @param policy how its runs are split, or null for the project's own
 * @param decryptor the decryptor of an invented item's copies; given when, and only when, the source is invented. An
 *        invented item keeps its typed ME, TE and cost unused, so that switching back to typed finds them
 */
@ValueObject
public record ProjectItem(
        TypeId type, BlueprintSource source, int me, int te, BigDecimal blueprintCostPerRun, FacilityId facility,
        SplitPolicy policy, DecryptorChoice decryptor) {

    /** Far above any real amount, and well within what the database column holds. */
    private static final BigDecimal MOST = new BigDecimal("1000000000000000");

    public ProjectItem {
        if (type == null || source == null || blueprintCostPerRun == null || blueprintCostPerRun.signum() < 0) {
            throw new IllegalArgumentException("An item needs a type, a source and a blueprint cost of 0 or more");
        }
        if (me < 0 || me > 10 || te < 0 || te > 20) {
            throw new IllegalArgumentException("ME is from 0 to 10 and TE from 0 to 20, was " + me + " and " + te);
        }
        if ((source == BlueprintSource.INVENTED) != (decryptor != null)) {
            throw new IllegalArgumentException("A decryptor is chosen when, and only when, the item is invented");
        }
    }

    /** An item that is not invented. */
    public ProjectItem(
            TypeId type, BlueprintSource source, int me, int te, BigDecimal blueprintCostPerRun, FacilityId facility,
            SplitPolicy policy) {
        this(type, source, me, te, blueprintCostPerRun, facility, policy, null);
    }

    /** Refuses a cost too large to store, for a value as it is entered. */
    public void requireEnterable() {
        if (blueprintCostPerRun.compareTo(MOST) > 0) {
            throw new IllegalArgumentException("The blueprint cost is at most " + MOST);
        }
    }

    /** An item at the plan's ME 10 and TE 20, in the project's default facility, with nothing else chosen. */
    public static ProjectItem typed(TypeId type) {
        return new ProjectItem(type, BlueprintSource.TYPED, Costing.ME, Costing.TE, BigDecimal.ZERO, null, null);
    }

    /**
     * An item built from invented copies with the cheapest decryptor, in the project's default facility. Its typed values, which are
     * kept for when it goes to typed, start at those of a copy invented with no decryptor and not at the plan's 10 and 20 (the developer,
     * 2026-12-06), so that switching to typed starts from what the invention would have given.
     */
    public static ProjectItem invented(TypeId type) {
        return new ProjectItem(type, BlueprintSource.INVENTED, InventionCosting.BASE_ME, InventionCosting.BASE_TE, BigDecimal.ZERO,
                null, null, DecryptorChoice.CHEAPEST);
    }
}
