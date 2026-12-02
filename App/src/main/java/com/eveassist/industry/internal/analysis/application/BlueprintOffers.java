package com.eveassist.industry.internal.analysis.application;

import com.eveassist.identity.ReadsNoAccountData;
import com.eveassist.industry.internal.analysis.domain.BlueprintOffer;
import com.eveassist.industry.internal.analysis.domain.ItemRules;
import com.eveassist.market.MarketService;
import com.eveassist.sde.SdeService;
import com.eveassist.sde.ProductClass;
import com.eveassist.sde.TypeId;
import java.util.function.Function;
import java.util.stream.Collectors;
import org.springframework.stereotype.Component;

/**
 * How each item's blueprint can be had, from the SDE and the stored public contracts. Contracts are asked only about the
 * blueprints no NPC sells of level one items and of Tech II ones that cannot be invented, all at once for each run of an
 * analysis.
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

    private boolean polarized(TypeId product) {
        return sde.productKind(product).filter(kind -> kind.productClass() == ProductClass.POLARIZED_WEAPON).isPresent();
    }

    /** A look-up for one run, with the contracts as they are when it is made. */
    Function<TypeId, BlueprintOffer> forOneRun() {
        // by product: the blueprint to look for on contracts
        var wanted = sde.blueprints().entrySet().stream()
                .filter(entry -> !entry.getValue().soldByNpcs())
                .filter(entry -> sde.productKind(entry.getKey()).filter(ItemRules::fromNpcsOrContracts).isPresent())
                .collect(Collectors.toMap(entry -> entry.getKey(), entry -> entry.getValue().type()));
        // the copies priced are those of ME 0 / TE 0, or where there are none, the better ones that are offered
        var quotes = market.bpcPrices(wanted.values(), 0, 0);
        // a Polarized weapon's blueprint that no contract offers now falls back on the last price found
        var unoffered = wanted.entrySet().stream()
                .filter(entry -> !quotes.containsKey(entry.getValue()) && polarized(entry.getKey()))
                .map(entry -> entry.getValue()).toList();
        var earlier = market.lastBpcPrices(unoffered, 0, 0);
        return product -> {
            var blueprint = wanted.get(product);
            if (blueprint == null) {
                return BlueprintOffer.MARKET;
            }
            var quote = quotes.get(blueprint);
            if (quote != null) {
                return BlueprintOffer.contract(quote.perRun());
            }
            var last = earlier.get(blueprint);
            if (last != null) {
                return BlueprintOffer.earlierContract(last.perRun(), last.asOf());
            }
            // copies of a Polarized weapon keep coming from Sleeper Caches, so it is never taken to be out of reach
            return polarized(product) ? BlueprintOffer.NO_CONTRACT_PRICE : BlueprintOffer.UNOBTAINABLE;
        };
    }
}
