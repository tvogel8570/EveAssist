package com.eveassist.industry;

import com.eveassist.sde.TypeId;
import java.math.BigDecimal;
import java.util.Map;
import java.util.Set;
import org.jmolecules.ddd.annotation.ValueObject;

/**
 * An item a market analysis offers to a new project: what to build, how many, and what the analysis decided and worked out for it.
 * Public because the analysis and the project are separate features of {@code industry}, and neither may use the other's internals.
 *
 * @param type the item
 * @param quantity how many, the analysis's {@code unitsMade}
 * @param boughtParts the parts the analysis bought for this item
 * @param builtParts the parts the analysis built for it, which a project cannot buy if another item bought them
 *        ({@code documentation/requirements/market-analysis.md}, Build or buy carried over)
 * @param analysisUnitCost the cost of a unit as the analysis worked it out, or null
 * @param analysisMarginPercent the margin as the analysis worked it out, or null when it had none
 * @param terms how the analysis costed each item it built for this one (the item itself and the parts), by type: the blueprint's ME,
 *        TE and cost per run. Only the types it could say this for: an item built from invented copies is left to the project's
 *        invention settings, and a result stored before this was kept has none
 */
@ValueObject
public record ProjectItemOffer(
        TypeId type, long quantity, Set<TypeId> boughtParts, Set<TypeId> builtParts, BigDecimal analysisUnitCost,
        BigDecimal analysisMarginPercent, Map<TypeId, BuildTerms> terms) {

    /** The blueprint an item is built from: its efficiencies and what a run is charged for it. */
    public record BuildTerms(int me, int te, BigDecimal blueprintCostPerRun) {
    }

    /** Without terms: the items are costed at the project's defaults. */
    public ProjectItemOffer(TypeId type, long quantity, Set<TypeId> boughtParts, Set<TypeId> builtParts, BigDecimal analysisUnitCost,
            BigDecimal analysisMarginPercent) {
        this(type, quantity, boughtParts, builtParts, analysisUnitCost, analysisMarginPercent, Map.of());
    }

    /** The most a project holds of one product. */
    public static final long MAX_QUANTITY = 1_000_000;

    public ProjectItemOffer {
        boughtParts = Set.copyOf(boughtParts);
        builtParts = Set.copyOf(builtParts);
        terms = Map.copyOf(terms);
    }
}
