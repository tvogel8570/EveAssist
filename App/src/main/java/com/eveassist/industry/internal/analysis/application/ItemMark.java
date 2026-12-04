package com.eveassist.industry.internal.analysis.application;

import java.math.BigDecimal;
import java.time.Instant;

/**
 * An item the user marked in an analysis's result, to come back to or to build. It outlasts the runs that replace the result.
 *
 * @param marginWhenMarked the item's margin in the result it was marked in, or null when it had none
 */
public record ItemMark(int typeId, Instant markedAt, BigDecimal marginWhenMarked) {
}
