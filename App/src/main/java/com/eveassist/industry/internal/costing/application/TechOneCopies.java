package com.eveassist.industry.internal.costing.application;

import com.eveassist.identity.ReadsNoAccountData;
import com.eveassist.industry.internal.costing.domain.InventionCosting.TechOneCopy;
import com.eveassist.market.MarketService;
import com.eveassist.sde.SdeService;
import com.eveassist.sde.TypeId;
import java.util.Collection;
import java.util.Optional;
import java.util.function.Function;
import java.util.stream.Collectors;
import org.springframework.stereotype.Component;

/**
 * How a copy of a Tech I blueprint is had for invention, from the SDE and the stored public contracts. Shared by the analysis
 * and by projects (documentation/architecture/invention-in-plans-and-projects.md).
 */
@Component
@ReadsNoAccountData
public class TechOneCopies {

    private final SdeService sde;
    private final MarketService market;

    TechOneCopies(SdeService sde, MarketService market) {
        this.sde = sde;
        this.market = market;
    }

    /**
     * How a copy of each of these Tech I blueprints is had: copied from the original when NPCs sell it, otherwise bought from
     * contracts at the price per run of an ME 0 / TE 0 copy (the Triglavian and EDENCOM lines come from loyalty point stores as
     * such copies, the developer, 2026-12-02), and not at all when no contract offers one. Contracts are asked once, for all of
     * them.
     */
    public Function<TypeId, Optional<TechOneCopy>> of(Collection<TypeId> techOneBlueprints) {
        var npcSold = sde.blueprints().values().stream().filter(blueprint -> blueprint.soldByNpcs())
                .map(blueprint -> blueprint.type()).collect(Collectors.toUnmodifiableSet());
        var quotes = market.bpcPrices(techOneBlueprints.stream().filter(blueprint -> !npcSold.contains(blueprint)).toList(), 0, 0);
        return blueprint -> {
            if (npcSold.contains(blueprint)) {
                return Optional.of(new TechOneCopy.Copied());
            }
            var quote = quotes.get(blueprint);
            return quote == null ? Optional.empty() : Optional.of(new TechOneCopy.Bought(quote.perRun()));
        };
    }
}
