package com.eveassist.planetary.internal.domain;

import java.util.ArrayList;
import java.util.List;

/** Which pilot builds which colony. */
public final class PilotRota {

    private PilotRota() {
    }

    /**
     * Deals the colonies out one pilot at a time. They come ordered by planet with no more on a planet than there are
     * pilots, so no pilot is given the same planet twice.
     *
     * @return each pilot's colonies
     */
    public static List<List<ColonyAllocation.Colony>> deal(List<ColonyAllocation.Colony> colonies, int pilots) {
        var result = new ArrayList<List<ColonyAllocation.Colony>>();
        for (int pilot = 0; pilot < pilots; pilot++) {
            var mine = new ArrayList<ColonyAllocation.Colony>();
            for (int i = pilot; i < colonies.size(); i += pilots) {
                mine.add(colonies.get(i));
            }
            result.add(List.copyOf(mine));
        }
        return List.copyOf(result);
    }
}
