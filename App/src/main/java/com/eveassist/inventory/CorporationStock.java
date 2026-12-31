package com.eveassist.inventory;

import com.eveassist.identity.Viewer;
import java.util.List;

/**
 * What the account's corporations hold, as far as a project's stock is concerned. It reads what is stored and never
 * starts a fetch.
 */
public interface CorporationStock {

    /**
     * The assembled containers of the viewer's corporations, by corporation, place and name. Empty while the
     * Corporation assets feature is off. Never another account's.
     */
    List<StockContainer> containers(Viewer viewer);
}
