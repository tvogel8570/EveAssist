package com.eveassist.planetary.internal.application;

import com.eveassist.planetary.internal.domain.PriceRisk;
import com.eveassist.sde.TypeId;
import java.math.BigDecimal;
import java.util.List;

/**
 * Who builds what in a system. ISK is for {@value SystemPlanner#DAYS} days.
 *
 * @param perPilot what a pilot earns on average over the months, or null when no colony was placed
 * @param worstPerPilot that in the month that paid the plan least, among those all its products traded in; or null
 * @param bestPerPilot that in the month that paid most; or null
 * @param leastPilot what the pilot with the least earns on average
 * @param mostPilot what the pilot with the most earns on average
 * @param unlimitedPerPilot what a pilot would earn with no pilot limit
 * @param stressedPerPilot what a pilot would earn with every product at its own worst month at once, or null when no
 *        colony was placed
 * @param products by the part of the plan's ISK they bring, the largest first
 * @param leftOutJumpy the products the system could have made that were left out because their price swings
 * @param excluded the products the user left out
 * @param historyRead false while no planetary product's history has been read, so there is nothing to plan with
 */
public record SystemPlan(String system, List<PlanetPlan> planets, List<PilotPlan> pilots, int placed, int wanted,
        BigDecimal perPilot, BigDecimal worstPerPilot, BigDecimal bestPerPilot, BigDecimal leastPilot,
        BigDecimal mostPilot, BigDecimal unlimitedPerPilot, BigDecimal stressedPerPilot, List<ProductLine> products, List<SharedResource> shared,
        List<FactoryProduct> factoryProducts, List<String> leftOutJumpy, List<Excluded> excluded, boolean historyRead) {

    /** A product the user does not want made. */
    public record Excluded(TypeId type, String product) {
    }

    /** A planet; its kind is null when no extractor goes on it. */
    public record PlanetPlan(String name, String kind, List<ColonyLine> colonies) {
    }

    /** The colonies of one product on a planet, one to a pilot. */
    public record ColonyLine(String product, int pilots, BigDecimal isk) {
    }

    public record PilotPlan(int number, List<PilotColony> colonies, BigDecimal isk) {
    }

    public record PilotColony(String planet, String product) {
    }

    /**
     * What the plan makes of one product.
     *
     * @param marketSharePercent its share of The Forge's daily volume, or null when none traded
     * @param iskSharePercent the part of the plan's ISK it brings
     */
    public record ProductLine(TypeId type, String product, int colonies, BigDecimal unitsPerDay, BigDecimal marketSharePercent,
            BigDecimal iskSharePercent, PriceRisk risk) {
    }

    /** More colonies on a planet extract a resource than the per-product limit allows of one product. */
    public record SharedResource(String planet, String resource, int colonies) {
    }

    /** A product the system has the resources for, which needs a factory planet, so it is not allocated. */
    public record FactoryProduct(String product, int tier, BigDecimal netPerP1) {
    }
}
