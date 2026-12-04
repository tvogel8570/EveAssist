package com.eveassist.industry.internal.analysis.domain;

import com.eveassist.industry.internal.costing.domain.PartChoice;
import com.eveassist.industry.internal.project.costing.domain.ProjectCost;
import com.eveassist.sde.TypeId;
import java.math.BigDecimal;
import java.util.List;
import org.jmolecules.ddd.annotation.ValueObject;

/**
 * One item of an analysis. When a material has no price, or the item cannot be sold at the selling basis, it has no
 * margin, profit or cost per unit: a figure that leaves something out is not given.
 *
 * @param units what the runs make
 * @param salePrice one unit's price at the selling basis, before fees, or null
 * @param marginPercent profit after fees as a part of the sale price, or null
 * @param seconds the time of all the jobs one after another
 * @param cost the costing of the runs, kept so that the result can be explained
 * @param invented the invented copy the item is built from, the cheapest of its decryptor options, or null for an item
 *        whose blueprint is not invented or has no option
 */
@ValueObject
public record ItemResult(
        TypeId type, int runs, long units, BigDecimal salePrice, BigDecimal costPerUnit, BigDecimal profitPerUnit,
        BigDecimal marginPercent, long seconds, List<ItemWarning> warnings, ProjectCost cost, PartChoice.Parts parts,
        com.eveassist.industry.internal.costing.domain.InventedCopy invented, List<InventedPart> inventedParts) {

    /** A part built from invented copies, the cheapest way it could be (step 5), and the runs the item needs of it. */
    public record InventedPart(TypeId part, com.eveassist.industry.internal.costing.domain.InventedCopy copy, long runs) {
    }

    public ItemResult {
        warnings = List.copyOf(warnings);
        inventedParts = List.copyOf(inventedParts);
    }

    /**
     * The expected time to invent the copies the runs need, of the item and of its invented parts: the attempts they take,
     * copying and inventing each, rounded to the second. Null for an item with nothing invented. An expectation, as the
     * cost is.
     */
    public Long inventionSeconds() {
        if (invented == null && inventedParts.isEmpty()) {
            return null;
        }
        var seconds = java.math.BigDecimal.ZERO;
        if (invented != null) {
            seconds = seconds.add(invented.attemptsFor(runs).multiply(java.math.BigDecimal.valueOf(invented.secondsPerAttempt())));
        }
        for (var part : inventedParts) {
            seconds = seconds.add(part.copy().attemptsFor(part.runs()).multiply(java.math.BigDecimal.valueOf(part.copy().secondsPerAttempt())));
        }
        return seconds.setScale(0, java.math.RoundingMode.HALF_UP).longValueExact();
    }
}
