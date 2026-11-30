package com.eveassist.market;

import com.eveassist.market.internal.MarketPriceRepository;
import com.eveassist.market.internal.TradeHub;
import com.eveassist.sde.TypeId;
import java.util.Collection;
import java.util.stream.Collectors;
import java.util.Map;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * The Jita prices of many items at once, from the snapshot the order book loader keeps. It asks ESI nothing. Public data
 * shared by all users, so these calls take no viewer.
 */
@Service
public class PriceSnapshotService {

    private final MarketPriceRepository prices;

    PriceSnapshotService(MarketPriceRepository prices) {
        this.prices = prices;
    }

    @Transactional(readOnly = true)
    public SnapshotQuotes jita(Collection<TypeId> types) {
        var region = TradeHub.JITA.regionId();
        var asOf = prices.asOf(region);
        var quotes = prices.pricesOf(region, types).entrySet().stream().collect(Collectors.toMap(Map.Entry::getKey,
                entry -> new SnapshotQuote(entry.getValue().sell(), entry.getValue().buy())));
        return new SnapshotQuotes(quotes, asOf.orElse(null));
    }
}
