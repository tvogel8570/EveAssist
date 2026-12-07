package com.eveassist.industry.internal.costing.application;

import com.eveassist.identity.ReadsNoAccountData;
import com.eveassist.market.JitaQuote;
import com.eveassist.market.JitaQuotes;
import com.eveassist.market.MarketService;
import com.eveassist.sde.Blueprint;
import com.eveassist.sde.ProductKind;
import com.eveassist.sde.SdeService;
import com.eveassist.sde.TypeId;
import java.util.Collection;
import java.util.HashMap;
import java.util.HashSet;
import java.util.Map;
import java.util.Set;
import java.util.stream.Collectors;
import org.springframework.stereotype.Component;

/**
 * What inventing an item takes that a plan or a project prices, and how those prices are fetched. Shared by plans and projects
 * (documentation/architecture/invention-in-plans-and-projects.md, steps 3 and 7), so that both price an invented item alike.
 */
@Component
@ReadsNoAccountData
public class InventionInputs {

    private final SdeService sde;
    private final MarketService market;

    InventionInputs(SdeService sde, MarketService market) {
        this.sde = sde;
        this.market = market;
    }

    /** True for an item whose blueprint is invented, which can be built from invented copies. */
    public boolean invented(TypeId type) {
        return sde.productKind(type).filter(ProductKind::invented).isPresent() && sde.inventionOf(type).isPresent();
    }

    /**
     * What inventing the invented Tech II items among these takes: the datacores of every source, every decryptor, since the
     * cheapest is only known when each is costed, and the Tech I blueprints no NPC sells, whose copies are priced from contracts.
     */
    public Set<TypeId> typesFor(Collection<TypeId> types) {
        var needed = new HashSet<TypeId>();
        var contracts = contractBlueprints();
        for (var type : types) {
            if (sde.productKind(type).filter(ProductKind::invented).isEmpty()) {
                continue;
            }
            sde.inventionOf(type).ifPresent(recipe -> {
                recipe.sources().forEach(source -> {
                    source.datacores().forEach(datacore -> needed.add(datacore.material()));
                    if (contracts.contains(source.blueprint())) {
                        needed.add(source.blueprint());
                    }
                });
                sde.decryptors().forEach(decryptor -> needed.add(decryptor.type()));
            });
        }
        return needed;
    }

    /** True for a blueprint whose copies are priced from contracts, per run: one no NPC sells. */
    public boolean pricedFromContracts(TypeId type) {
        return contractBlueprints().contains(type);
    }

    /**
     * Current prices: Jita's orders for everything but the blueprints priced from contracts, and for those the price a run of an
     * ME 0 / TE 0 copy, on both sides. Jita is never asked for a blueprint.
     */
    public JitaQuotes currentPrices(Collection<TypeId> types) {
        var contracts = types.stream().filter(this::pricedFromContracts).toList();
        var orders = types.stream().filter(type -> !pricedFromContracts(type)).toList();
        var fetched = orders.isEmpty() ? new JitaQuotes(Map.of(), Map.of()) : market.currentPrices(orders);
        if (contracts.isEmpty()) {
            return fetched;
        }
        var quotes = new HashMap<>(fetched.quotes());
        quotes.putAll(contractPrices(contracts));
        return new JitaQuotes(quotes, fetched.failed());
    }

    /**
     * The price a run of an ME 0 / TE 0 copy of each of these blueprints, on both sides, from the stored public contracts: ESI is
     * not asked. A blueprint no contract offers has none.
     */
    public Map<TypeId, JitaQuote> contractPrices(Collection<TypeId> blueprints) {
        var quotes = new HashMap<TypeId, JitaQuote>();
        market.bpcPrices(blueprints, 0, 0).forEach((blueprint, quote) ->
                quotes.put(blueprint, new JitaQuote(blueprint, quote.perRun(), quote.perRun(), quote.asOf())));
        return quotes;
    }

    private Set<TypeId> contractBlueprints() {
        return sde.blueprints().values().stream().filter(blueprint -> !blueprint.soldByNpcs()).map(Blueprint::type)
                .collect(Collectors.toUnmodifiableSet());
    }
}
