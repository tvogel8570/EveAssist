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
        com.eveassist.industry.internal.costing.domain.InventedCopy invented) {

    public ItemResult {
        warnings = List.copyOf(warnings);
    }

    /**
     * The expected time to invent the copies the runs need: the attempts they take, copying and inventing each, rounded
     * to the second. Null for an item not built from invented copies. An expectation, as the cost is.
     */
    public Long inventionSeconds() {
        if (invented == null) {
            return null;
        }
        return invented.attemptsFor(runs).multiply(java.math.BigDecimal.valueOf(invented.secondsPerAttempt()))
                .setScale(0, java.math.RoundingMode.HALF_UP).longValueExact();
    }
}
