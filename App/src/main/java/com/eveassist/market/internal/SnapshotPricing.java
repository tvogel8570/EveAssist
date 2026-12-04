package com.eveassist.market.internal;

import com.eveassist.esi.MarketOrder;
import com.eveassist.market.SellDepth;
import com.eveassist.sde.TypeId;
import java.math.BigDecimal;
import java.time.Instant;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;

/**
 * Every item's price from one hub's orders, by the same {@link PriceRule} and share as the per-item prices, and what the
 * region's other sell orders say beside it.
 */
final class SnapshotPricing {

    /** An item's prices and its sell side's depth. */
    record Priced(SnapshotPrice price, SellDepth depth) {
    }

    private SnapshotPricing() {
    }

    /**
     * @param orders the hub's orders and the region's sell orders elsewhere; only the hub's give prices. An item with no order at the
     *        hub has no price, whatever the region offers.
     */
    static Map<TypeId, Priced> prices(List<MarketOrder> orders, long hubStationId) {
        var hub = new HashMap<Integer, Map<Boolean, List<PriceRule.BookOrder>>>();
        var outside = new HashMap<Integer, List<MarketOrder>>();
        for (var order : orders) {
            if (order.locationId() == hubStationId) {
                hub.computeIfAbsent(order.typeId(), type -> new HashMap<>())
                        .computeIfAbsent(order.buy(), side -> new ArrayList<>())
                        .add(new PriceRule.BookOrder(order.price(), order.volumeRemain(), order.issued()));
            } else if (!order.buy()) {
                outside.computeIfAbsent(order.typeId(), type -> new ArrayList<>()).add(order);
            }
        }
        var result = new HashMap<TypeId, Priced>();
        hub.forEach((type, sides) -> {
            var sells = sides.getOrDefault(false, List.<PriceRule.BookOrder>of());
            var taken = PriceRule.taken(sells, false, PriceRule.DEFAULT_SHARE);
            var sell = PriceRule.price(sells, false, PriceRule.DEFAULT_SHARE).orElse(null);
            var buy = PriceRule.price(sides.getOrDefault(true, List.of()), true, PriceRule.DEFAULT_SHARE).orElse(null);
            if (sell == null && buy == null) {
                return;
            }
            var setAt = taken.stream().map(part -> part.order().issued()).filter(Objects::nonNull).max(Instant::compareTo).orElse(null);
            var elsewhere = outside.getOrDefault(type, List.of());
            var lowest = elsewhere.stream().map(MarketOrder::price).min(BigDecimal::compareTo).orElse(null);
            Long below = sell == null ? null
                    : elsewhere.stream().filter(order -> order.price().compareTo(sell) < 0).mapToLong(MarketOrder::volumeRemain).sum();
            result.put(new TypeId(type), new Priced(new SnapshotPrice(sell, buy), new SellDepth(sells.size(), setAt, lowest, below)));
        });
        return result;
    }

    /** The prices alone. */
    static Map<TypeId, SnapshotPrice> pricesOnly(Map<TypeId, Priced> priced) {
        var result = new HashMap<TypeId, SnapshotPrice>();
        priced.forEach((type, item) -> result.put(type, item.price()));
        return result;
    }

    /** The sell depths alone. */
    static Map<TypeId, SellDepth> depthsOnly(Map<TypeId, Priced> priced) {
        var result = new HashMap<TypeId, SellDepth>();
        priced.forEach((type, item) -> result.put(type, item.depth()));
        return result;
    }
}
