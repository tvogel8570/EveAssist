package com.eveassist.industry.internal.costing.domain;

import com.eveassist.sde.TypeId;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.function.Function;

/**
 * Chooses how a plan invents each item it builds from invented copies (decision P1 of
 * documentation/architecture/invention-in-plans-and-projects.md): the decryptor, or none, that gives the plan its lowest total,
 * <b>one item at a time</b> in the order costing reaches them, each with the others held, as a project's "cheapest" does
 * ({@code CheapestBuilds}). A plan keeps no choice: it is made again at each costing.
 */
public final class PlanInventions {

    private PlanInventions() {
    }

    /**
     * The way each invented item is built.
     *
     * @param ways the ways an item can be invented, the first being where it starts and what is kept on a tie; empty for an item
     *        that is not built from invented copies
     */
    public static Map<TypeId, InventedWay> choose(
            Costing costing, List<PlanProduct> products, Set<TypeId> boughtParts, Function<TypeId, List<InventedWay>> ways) {
        var chosen = new HashMap<TypeId, InventedWay>();
        var start = costing.cost(products, boughtParts);
        var order = start.lines().stream().filter(LineCost::built).map(LineCost::type)
                .filter(type -> !ways.apply(type).isEmpty()).toList();
        order.forEach(type -> chosen.put(type, ways.apply(type).getFirst()));
        for (var type : order) {
            var options = ways.apply(type);
            if (options.size() < 2) {
                continue;
            }
            var best = options.getFirst();
            var lowest = costing.cost(products, boughtParts, chosen).total();
            for (var option : options.subList(1, options.size())) {
                chosen.put(type, option);
                var total = costing.cost(products, boughtParts, chosen).total();
                if (total.compareTo(lowest) < 0) {
                    lowest = total;
                    best = option;
                }
            }
            chosen.put(type, best);
        }
        return chosen;
    }
}
