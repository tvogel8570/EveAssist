package com.eveassist.industry.internal.plan.application;

/**
 * What a plan builds of one item: the units it needs, the runs of the blueprint that makes them, the units those runs
 * make (the surplus is what is left over) and how long they take in all. An item built from invented copies has
 * {@code invented} set, with its decryptor's name (null for none) and its whole attempts and copies; any other has none.
 */
public record PlanRunLine(
        int typeId, String name, boolean product, long quantity, long runs, long unitsMade, long seconds, boolean invented,
        String decryptor, long attempts, long copies) {

    /** An item built from a blueprint of its own. */
    public PlanRunLine(int typeId, String name, boolean product, long quantity, long runs, long unitsMade, long seconds) {
        this(typeId, name, product, quantity, runs, unitsMade, seconds, false, null, 0, 0);
    }

    public long surplus() {
        return unitsMade - quantity;
    }
}
