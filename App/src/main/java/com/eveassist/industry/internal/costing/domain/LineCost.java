package com.eveassist.industry.internal.costing.domain;

import com.eveassist.sde.TypeId;
import java.math.BigDecimal;
import org.jmolecules.ddd.annotation.ValueObject;

/**
 * One item in a costed plan. A buildable item has a blueprint, and may still be bought. A built item has no price of its
 * own, and a bought item may have no known price. A built item also has the runs its blueprint needs, the units those
 * runs make and the seconds they take (all three are 0 for an item that is bought), and {@code invention} when it is built
 * from invented copies (null otherwise).
 */
@ValueObject
public record LineCost(
        TypeId type, long quantity, boolean buildable, boolean built, BigDecimal unitPrice, BigDecimal cost,
        long runs, long unitsMade, long seconds, Invention invention) {

    /**
     * How an item is invented in a plan.
     *
     * @param decryptor the decryptor its attempts use, or null for none
     * @param attempts the whole attempts expected to give the copies
     * @param copies the copies its runs are built from, one job each
     */
    public record Invention(TypeId decryptor, long attempts, long copies) {
    }

    /** An item not built from invented copies. */
    public LineCost(
            TypeId type, long quantity, boolean buildable, boolean built, BigDecimal unitPrice, BigDecimal cost,
            long runs, long unitsMade, long seconds) {
        this(type, quantity, buildable, built, unitPrice, cost, runs, unitsMade, seconds, null);
    }

    /** An item that is bought, so it has no runs. */
    public static LineCost bought(
            TypeId type, long quantity, boolean buildable, BigDecimal unitPrice, BigDecimal cost) {
        return new LineCost(type, quantity, buildable, false, unitPrice, cost, 0, 0, 0);
    }
}
