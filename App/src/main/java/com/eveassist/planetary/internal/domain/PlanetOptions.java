package com.eveassist.planetary.internal.domain;

import com.eveassist.sde.TypeId;
import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * The best a planet can earn with each number of colonies on it, within a limit. Every way of sharing the colonies
 * between the products is tried, which is small: a planet type has five resources, and so few products.
 */
final class PlanetOptions {

    /** The colonies of the best mix, one entry each, and what they earn together. */
    record Mix(List<ColonyOption> colonies, BigDecimal value) {
    }

    private final List<ColonyOption> options;
    private final ColonyLimit limit;
    private final Mix[] best;
    private final int[] counts;

    private PlanetOptions(List<ColonyOption> options, ColonyLimit limit, int most) {
        this.options = options;
        this.limit = limit;
        this.best = new Mix[most + 1];
        this.counts = new int[options.size()];
    }

    /**
     * @param most the most colonies to put on the planet
     * @return the best mix of each number of colonies from 0 up; the list ends at the most that fit within the limit
     */
    static List<Mix> of(List<ColonyOption> offered, ColonyLimit limit, int most) {
        var options = offered.stream().sorted(Comparator.comparing(ColonyOption::name)).toList();
        if (limit.rule() == ColonyLimit.Rule.NONE) {
            return unlimited(options, most);
        }
        var search = new PlanetOptions(options, limit, most);
        search.count(0, 0, BigDecimal.ZERO, new HashMap<>());
        var result = new ArrayList<Mix>();
        for (var mix : search.best) {
            if (mix == null) {
                break;
            }
            result.add(mix);
        }
        return result;
    }

    /** With no limit every colony is the one that earns most. */
    private static List<Mix> unlimited(List<ColonyOption> options, int most) {
        var result = new ArrayList<Mix>();
        result.add(new Mix(List.of(), BigDecimal.ZERO));
        var richest = options.stream().reduce((first, next) -> next.value().compareTo(first.value()) > 0 ? next : first);
        richest.ifPresent(option -> {
            for (int count = 1; count <= most; count++) {
                result.add(new Mix(java.util.Collections.nCopies(count, option),
                        option.value().multiply(BigDecimal.valueOf(count))));
            }
        });
        return result;
    }

    // the larger counts of the earlier names are tried first, and only a better value replaces, so ties go to them
    private void count(int index, int colonies, BigDecimal value, Map<TypeId, Integer> used) {
        if (index == options.size()) {
            if (best[colonies] == null || value.compareTo(best[colonies].value()) > 0) {
                best[colonies] = new Mix(chosen(), value);
            }
            return;
        }
        var option = options.get(index);
        int most = Math.min(best.length - 1 - colonies, room(option, used));
        for (int count = most; count >= 0; count--) {
            counts[index] = count;
            use(option, used, count);
            count(index + 1, colonies + count, value.add(option.value().multiply(BigDecimal.valueOf(count))), used);
            use(option, used, -count);
        }
        counts[index] = 0;
    }

    private int room(ColonyOption option, Map<TypeId, Integer> used) {
        if (limit.rule() == ColonyLimit.Rule.PER_PRODUCT) {
            return limit.max();
        }
        return option.resources().stream().mapToInt(resource -> limit.max() - used.getOrDefault(resource, 0)).min()
                .orElse(limit.max());
    }

    private void use(ColonyOption option, Map<TypeId, Integer> used, int count) {
        if (limit.rule() == ColonyLimit.Rule.PER_RESOURCE) {
            option.resources().forEach(resource -> used.merge(resource, count, Integer::sum));
        }
    }

    private List<ColonyOption> chosen() {
        var result = new ArrayList<ColonyOption>();
        for (int i = 0; i < counts.length; i++) {
            for (int n = 0; n < counts[i]; n++) {
                result.add(options.get(i));
            }
        }
        return result;
    }
}
