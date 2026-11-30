package com.eveassist.market.internal;

import com.eveassist.esi.MarketOrder;
import com.eveassist.sde.TypeId;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/** Every item's price from one hub's orders, by the same {@link PriceRule} and share as the per-item prices. */
final class SnapshotPricing {

    private SnapshotPricing() {
    }

    static Map<TypeId, SnapshotPrice> prices(List<MarketOrder> orders) {
        var book = new HashMap<Integer, Map<Boolean, List<PriceRule.BookOrder>>>();
        for (var order : orders) {
            book.computeIfAbsent(order.typeId(), type -> new HashMap<>())
                    .computeIfAbsent(order.buy(), side -> new ArrayList<>())
                    .add(new PriceRule.BookOrder(order.price(), order.volumeRemain()));
        }
        var result = new HashMap<TypeId, SnapshotPrice>();
        book.forEach((type, sides) -> {
            var sell = PriceRule.price(sides.getOrDefault(false, List.of()), false, PriceRule.DEFAULT_SHARE).orElse(null);
            var buy = PriceRule.price(sides.getOrDefault(true, List.of()), true, PriceRule.DEFAULT_SHARE).orElse(null);
            if (sell != null || buy != null) {
                result.put(new TypeId(type), new SnapshotPrice(sell, buy));
            }
        });
        return result;
    }
}
