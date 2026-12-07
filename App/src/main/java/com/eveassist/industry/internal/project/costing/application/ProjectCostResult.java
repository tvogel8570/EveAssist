package com.eveassist.industry.internal.project.costing.application;

import com.eveassist.industry.ProjectId;
import com.eveassist.industry.internal.costing.domain.InventedCopy;
import com.eveassist.industry.internal.project.costing.domain.ProjectCost;
import com.eveassist.industry.internal.project.costing.domain.ProjectWarning;
import com.eveassist.industry.internal.project.costing.domain.SplitComparison;
import com.eveassist.market.AdjustedPriceAge;
import com.eveassist.sde.TypeId;
import java.time.Instant;
import java.util.List;
import java.util.Map;

/**
 * A project costed, with what a stored costing needs to say when it is out of date.
 *
 * @param costedProjectVersion the project's edit version this was costed for
 * @param sdeVersion the SDE import the recipes came from
 * @param pricesAsOf the age of the oldest price among what is bought, or null if nothing is
 * @param adjustedPricesAge how old the adjusted prices, which the install costs are worked out from, are: when they were last confirmed
 *         current and when ESI last changed them (see {@link AdjustedPriceAge}), or null if there are none
 * @param comparison the costing under the project's split policies next to the same project at least cost
 * @param warnings every warning, including the ones the use case adds to the costing's own (an item with no facility)
 * @param invented the invented copy each item built from invented copies was costed with, its decryptor among it
 */
public record ProjectCostResult(
        ProjectId project, long costedProjectVersion, String sdeVersion, Instant pricesAsOf, AdjustedPriceAge adjustedPricesAge,
        SplitComparison comparison, List<ProjectWarning> warnings, Map<TypeId, InventedCopy> invented) {

    public ProjectCostResult {
        warnings = List.copyOf(warnings);
        invented = Map.copyOf(invented);
    }

    /** The costing under the project's own policies. */
    public ProjectCost cost() {
        return comparison.chosen();
    }

    /** A quote can be issued only when nothing is missing and there is a price. Notices do not block it. */
    public boolean quotable() {
        return cost().quote() != null && warnings.stream().noneMatch(warning -> warning.kind().blocksQuote());
    }
}
