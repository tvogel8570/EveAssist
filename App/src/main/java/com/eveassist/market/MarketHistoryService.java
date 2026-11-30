package com.eveassist.market;

import com.eveassist.market.internal.MarketHistoryRepository;
import com.eveassist.market.internal.TradeHub;
import com.eveassist.sde.TypeId;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.util.Collection;
import java.util.HashMap;
import java.util.Map;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Figures from the stored market history of The Forge, for many items at once. It asks ESI nothing. Public data shared
 * by all users, so these calls take no viewer.
 */
@Service
public class MarketHistoryService {

    /** The days the figures are worked out over (agreed with the developer, 2026-11-26). */
    public static final int WINDOW_DAYS = 15;

    private final MarketHistoryRepository history;

    MarketHistoryService(MarketHistoryRepository history) {
        this.history = history;
    }

    /**
     * The figures of each item whose history has been read, over the {@value #WINDOW_DAYS} days that end with the latest
     * day stored for any item. An item that has not been read yet is left out, which is not the same as not traded.
     */
    @Transactional(readOnly = true)
    public Map<TypeId, HistoryFigures> figures(Collection<TypeId> types) {
        var days = BigDecimal.valueOf(WINDOW_DAYS);
        var result = new HashMap<TypeId, HistoryFigures>();
        history.totals(TradeHub.JITA.regionId(), types, WINDOW_DAYS).forEach((type, total) -> result.put(type,
                new HistoryFigures(total.daysTraded(),
                        total.units().divide(days, 2, RoundingMode.HALF_UP),
                        total.value().divide(days, 2, RoundingMode.HALF_UP),
                        total.units().signum() == 0 ? null : total.value().divide(total.units(), 6, RoundingMode.HALF_UP))));
        return result;
    }
}
