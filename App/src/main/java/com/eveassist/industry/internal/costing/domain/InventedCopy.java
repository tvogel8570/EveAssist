package com.eveassist.industry.internal.costing.domain;

import com.eveassist.sde.Decryptor;
import com.eveassist.sde.TypeId;
import java.math.BigDecimal;
import java.math.MathContext;
import java.util.List;
import org.jmolecules.ddd.annotation.ValueObject;

/**
 * What an invented Tech II copy costs, from one Tech I source and one decryptor or none. The amounts are those of one
 * attempt, which uses its datacores, decryptor and one run of a Tech I copy whatever its outcome. A run of the copy costs
 * the attempt spread over the runs a success gives, at the chance of success: an expectation, not a guarantee.
 *
 * @param source the Tech I blueprint the attempt uses a copy of
 * @param decryptor the decryptor used, or null for none
 * @param chance the chance of success, after skills and the decryptor (0.3792 for 37.92%)
 * @param runs the runs of the copy a success makes
 * @param me the copy's material efficiency
 * @param te the copy's time efficiency
 * @param datacores the datacores of an attempt, null when one has no price
 * @param decryptorCost the decryptor of an attempt, 0 for none, null when it has no price
 * @param techOneCopy one run of the Tech I copy: its copying job's install cost, or its contract price
 * @param techOneCopyBought whether that run is bought from contracts rather than copied
 * @param copying the install cost of copying one run, null when the copy is bought
 * @param invention the install cost of the invention job
 * @param copyingSeconds how long copying one run takes, 0 when the copy is bought
 * @param inventionSeconds how long the invention job takes
 * @param unpriced the datacores and decryptor that have no price, which leave the cost unknown
 */
@ValueObject
public record InventedCopy(
        TypeId source, Decryptor decryptor, BigDecimal chance, int runs, int me, int te, BigDecimal datacores,
        BigDecimal decryptorCost, BigDecimal techOneCopy, boolean techOneCopyBought, InstallCostBreakdown copying,
        InstallCostBreakdown invention, long copyingSeconds, long inventionSeconds, List<TypeId> unpriced) {

    private static final MathContext PRECISION = MathContext.DECIMAL64;

    public InventedCopy {
        unpriced = List.copyOf(unpriced);
    }

    /** Whether every part of an attempt has a price. */
    public boolean priced() {
        return unpriced.isEmpty();
    }

    /** What one attempt costs, null when something in it has no price. */
    public BigDecimal perAttempt() {
        if (!priced()) {
            return null;
        }
        return datacores.add(decryptorCost).add(techOneCopy).add(invention.total());
    }

    /** What one run of an invented copy costs: an attempt over the runs a success is expected to give. */
    public BigDecimal perRun() {
        var attempt = perAttempt();
        return attempt == null ? null : attempt.divide(chance.multiply(BigDecimal.valueOf(runs)), PRECISION);
    }

    /** The attempts expected to invent copies with that many runs in all. Not rounded: it is an expectation. */
    public BigDecimal attemptsFor(long runsNeeded) {
        return BigDecimal.valueOf(runsNeeded).divide(chance.multiply(BigDecimal.valueOf(runs)), PRECISION);
    }

    /** How long one attempt takes: copying one run, then inventing. */
    public long secondsPerAttempt() {
        return copyingSeconds + inventionSeconds;
    }
}
