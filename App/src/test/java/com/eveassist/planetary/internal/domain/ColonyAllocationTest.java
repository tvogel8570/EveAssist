package com.eveassist.planetary.internal.domain;

import static org.assertj.core.api.Assertions.assertThat;

import com.eveassist.sde.TypeId;
import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Random;
import java.util.Set;
import java.util.stream.Collectors;
import org.junit.jupiter.api.Test;

class ColonyAllocationTest {

    private static ColonyOption option(int product, long value, int... resources) {
        var taken = java.util.Arrays.stream(resources).mapToObj(TypeId::new).collect(Collectors.toSet());
        return new ColonyOption(new TypeId(product), "Product " + product, taken, BigDecimal.valueOf(value));
    }

    private static ColonyAllocation.Site site(String planet, ColonyOption... options) {
        return new ColonyAllocation.Site(planet, List.of(options));
    }

    private static List<String> shown(List<ColonyAllocation.Colony> colonies) {
        return colonies.stream().map(colony -> colony.planet() + ":" + colony.option().product().value()).toList();
    }

    @Test
    void fillsThePlanetWithTheRichestProductUpToTheLimit() {
        var sites = List.of(site("I", option(1, 10, 100, 101), option(2, 7, 101, 102)));

        var colonies = ColonyAllocation.allocate(sites, 4, 1, new ColonyLimit(ColonyLimit.Rule.PER_PRODUCT, 3));

        assertThat(shown(colonies)).containsExactly("I:1", "I:1", "I:1", "I:2");
    }

    @Test
    void aLimitPerResourceCountsEveryProductThatExtractsIt() {
        // both use resource 101, so three colonies in all may use it
        var sites = List.of(site("I", option(1, 10, 100, 101), option(2, 7, 101, 102)));

        var colonies = ColonyAllocation.allocate(sites, 4, 1, new ColonyLimit(ColonyLimit.Rule.PER_RESOURCE, 3));

        assertThat(shown(colonies)).containsExactly("I:1", "I:1", "I:1");
    }

    @Test
    void withNoLimitAPlanetStillHoldsNoMoreColoniesThanThereArePilots() {
        var sites = List.of(site("I", option(1, 10, 100, 101)), site("II", option(2, 7, 101, 102)));

        var colonies = ColonyAllocation.allocate(sites, 2, 6, ColonyLimit.UNLIMITED);

        assertThat(shown(colonies)).containsExactly("I:1", "I:1", "II:2", "II:2");
    }

    @Test
    void placesAsManyAsCanBeAndThenTheRichestAndGivesTiesToTheEarlierPlanet() {
        var sites = List.of(site("I", option(1, 5, 100)), site("II", option(1, 5, 100)), site("III", option(2, 9, 101)));

        assertThat(shown(ColonyAllocation.allocate(sites, 1, 2, ColonyLimit.DEFAULT))).containsExactly("I:1", "III:2");
        assertThat(ColonyAllocation.allocate(List.of(site("I")), 3, 6, ColonyLimit.DEFAULT)).isEmpty();
        assertThat(ColonyAllocation.allocate(List.of(), 3, 6, ColonyLimit.DEFAULT)).isEmpty();
    }

    @Test
    void noPilotIsDealtTheSamePlanetTwice() {
        var sites = List.of(site("I", option(1, 10, 100)), site("II", option(2, 9, 101)), site("III", option(3, 8, 102)));
        var colonies = ColonyAllocation.allocate(sites, 7, 2, ColonyLimit.DEFAULT);

        var rota = PilotRota.deal(colonies, 7);

        assertThat(rota).hasSize(7).allSatisfy(mine -> assertThat(mine).hasSizeLessThanOrEqualTo(2)
                .extracting(ColonyAllocation.Colony::planet).doesNotHaveDuplicates());
        assertThat(rota.stream().mapToInt(List::size).sum()).isEqualTo(colonies.size()).isEqualTo(14);
    }

    @Test
    void matchesTryingEveryWayOnSmallRandomCasesForEachRule() {
        var random = new Random(20261226);
        for (int round = 0; round < 300; round++) {
            var sites = new ArrayList<ColonyAllocation.Site>();
            for (int planet = 0; planet < 1 + random.nextInt(2); planet++) {
                var options = new ArrayList<ColonyOption>();
                for (int product = 0; product < 1 + random.nextInt(3); product++) {
                    options.add(option(10 * planet + product, 1 + random.nextInt(20), random.nextInt(3),
                            3 + random.nextInt(2)));
                }
                sites.add(new ColonyAllocation.Site("P" + planet, options));
            }
            int pilots = 1 + random.nextInt(4);
            int each = 1 + random.nextInt(2);
            var limit = new ColonyLimit(ColonyLimit.Rule.values()[round % 3], 1 + random.nextInt(2));

            var colonies = ColonyAllocation.allocate(sites, pilots, each, limit);

            assertThat(allowed(colonies, pilots, limit)).isTrue();
            var best = everyWay(sites, 0, new ArrayList<>(), pilots, pilots * each, limit);
            assertThat(new long[] {colonies.size(), worth(colonies)}).as("round %d", round).containsExactly(best);
        }
    }

    private static long worth(List<ColonyAllocation.Colony> colonies) {
        return colonies.stream().mapToLong(colony -> colony.option().value().longValueExact()).sum();
    }

    private static boolean allowed(List<ColonyAllocation.Colony> colonies, int pilots, ColonyLimit limit) {
        var used = new HashMap<String, Integer>();
        for (var colony : colonies) {
            if (used.merge(colony.planet(), 1, Integer::sum) > pilots) {
                return false;
            }
            Set<TypeId> counted = switch (limit.rule()) {
                case PER_PRODUCT -> Set.of(colony.option().product());
                case PER_RESOURCE -> colony.option().resources();
                case NONE -> Set.of();
            };
            for (var type : counted) {
                if (used.merge(colony.planet() + "/" + type.value(), 1, Integer::sum) > limit.max()) {
                    return false;
                }
            }
        }
        return true;
    }

    /** The most colonies that can be placed, and the most that many are worth, by adding one colony at a time. */
    private static long[] everyWay(List<ColonyAllocation.Site> sites, int from, List<ColonyAllocation.Colony> placed,
            int pilots, int wanted, ColonyLimit limit) {
        var best = new long[] {placed.size(), worth(placed)};
        if (placed.size() == wanted) {
            return best;
        }
        var all = sites.stream().flatMap(site -> site.options().stream()
                .map(option -> new ColonyAllocation.Colony(site.planet(), option))).toList();
        for (int i = from; i < all.size(); i++) {
            placed.add(all.get(i));
            if (allowed(placed, pilots, limit)) {
                var found = everyWay(sites, i, placed, pilots, wanted, limit);
                if (found[0] > best[0] || found[0] == best[0] && found[1] > best[1]) {
                    best = found;
                }
            }
            placed.removeLast();
        }
        return best;
    }
}
