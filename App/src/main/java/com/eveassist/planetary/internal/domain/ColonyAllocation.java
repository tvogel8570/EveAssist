package com.eveassist.planetary.internal.domain;

import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;

/**
 * Which colonies go on which planet, so that as many as possible are placed and, of those ways, they earn most.
 */
public final class ColonyAllocation {

    /** A planet and the colonies it could hold. */
    public record Site(String planet, List<ColonyOption> options) {

        public Site {
            options = List.copyOf(options);
        }
    }

    /** One colony placed on a planet. */
    public record Colony(String planet, ColonyOption option) {
    }

    private ColonyAllocation() {
    }

    /**
     * A pilot has one colony per planet, so a planet holds no more colonies than there are pilots.
     *
     * @param sites the planets, in the order that decides ties: an earlier one is filled first
     * @return the colonies, by planet in the order given and then by product name; fewer than pilots times planets per
     *         pilot when the planets cannot hold them
     */
    public static List<Colony> allocate(List<Site> sites, int pilots, int planetsPerPilot, ColonyLimit limit) {
        if (pilots < 1 || planetsPerPilot < 1) {
            throw new IllegalArgumentException("There is at least one pilot, with at least one planet");
        }
        int wanted = Math.multiplyExact(pilots, planetsPerPilot);
        var known = new HashMap<List<ColonyOption>, List<PlanetOptions.Mix>>();
        var mixes = sites.stream()
                .map(site -> known.computeIfAbsent(site.options(), options -> PlanetOptions.of(options, limit, pilots)))
                .toList();

        // worked from the last planet to the first: value[i][n] is the best of n colonies on the planets from i on
        var value = new BigDecimal[sites.size() + 1][wanted + 1];
        var taken = new int[sites.size()][wanted + 1];
        value[sites.size()][0] = BigDecimal.ZERO;
        for (int i = sites.size() - 1; i >= 0; i--) {
            for (int total = 0; total <= wanted; total++) {
                // the most first, and only a better value replaces, so ties go to the earlier planet
                for (int here = Math.min(total, mixes.get(i).size() - 1); here >= 0; here--) {
                    var rest = value[i + 1][total - here];
                    if (rest == null) {
                        continue;
                    }
                    var sum = rest.add(mixes.get(i).get(here).value());
                    if (value[i][total] == null || sum.compareTo(value[i][total]) > 0) {
                        value[i][total] = sum;
                        taken[i][total] = here;
                    }
                }
            }
        }

        int total = wanted;
        while (value[0][total] == null) {
            total--;
        }
        var result = new ArrayList<Colony>();
        for (int i = 0; i < sites.size(); i++) {
            int here = taken[i][total];
            var planet = sites.get(i).planet();
            mixes.get(i).get(here).colonies().forEach(option -> result.add(new Colony(planet, option)));
            total -= here;
        }
        return result;
    }
}
