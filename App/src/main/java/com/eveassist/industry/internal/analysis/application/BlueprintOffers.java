package com.eveassist.industry.internal.analysis.application;

import com.eveassist.identity.ReadsNoAccountData;
import com.eveassist.industry.internal.analysis.domain.BlueprintOffer;
import com.eveassist.market.MarketService;
import com.eveassist.sde.SdeService;
import com.eveassist.sde.TypeId;
import java.util.HashMap;
import java.util.Map;
import java.util.function.Function;
import org.springframework.stereotype.Component;

/**
 * How each item's blueprint can be had, from the SDE and the stored public contracts. A contract is only asked about for a
 * blueprint the market does not sell, once for each run of an analysis.
 */
@Component
@ReadsNoAccountData
class BlueprintOffers {

    private final SdeService sde;
    private final MarketService market;

    BlueprintOffers(SdeService sde, MarketService market) {
        this.sde = sde;
        this.market = market;
    }

    /** A look-up that remembers its answers, for one run. */
    Function<TypeId, BlueprintOffer> forOneRun() {
        Map<TypeId, BlueprintOffer> known = new HashMap<>();
        return product -> {
            var offer = known.get(product);
            if (offer == null) {
                offer = offerOf(product);
                known.put(product, offer);
            }
            return offer;
        };
    }

    private BlueprintOffer offerOf(TypeId product) {
        var blueprint = sde.blueprintOf(product);
        if (blueprint.isEmpty() || blueprint.get().soldOnMarket()) {
            return BlueprintOffer.MARKET;
        }
        // the copies priced are those of ME 0 / TE 0, or where there are none, the better ones that are offered
        return market.bpcPrice(blueprint.get().type(), 0, 0)
                .map(quote -> BlueprintOffer.contract(quote.perRun()))
                .orElse(BlueprintOffer.UNOBTAINABLE);
    }
}
