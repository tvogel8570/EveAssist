package com.eveassist.inventory;

import com.eveassist.identity.Viewer;
import com.eveassist.sde.TypeId;
import java.util.Collection;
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

    /**
     * What these containers of the viewer's corporations hold that can be used: items that are not assembled, and
     * blueprints, assembled or not (ESI marks a blueprint copy as assembled). One entry per container and item.
     */
    List<StockItem> contents(Viewer viewer, Collection<Long> containerItemIds);

    /**
     * Where the viewer's characters and corporations hold these items, usable ones only as in {@link #contents}, and
     * not fitted to a ship. Characters' items are included while the Inventory feature is on, corporations' while the
     * Corporation assets feature is.
     */
    List<Holding> holdings(Viewer viewer, Collection<TypeId> types);

    /**
     * The blueprints of the viewer's characters and corporations, wherever they are: characters' while the Blueprints
     * feature is on, corporations' while the Corporation blueprints feature is. One in use in a job is not listed.
     */
    List<StockBlueprint> blueprints(Viewer viewer);

    /** Whether the viewer's account has the Corporation blueprints feature on. */
    boolean blueprintsEnabled(Viewer viewer);

    /** The corporations whose blueprints could not be read the last time, by name. */
    List<String> blueprintProblems(Viewer viewer);

    /** Where reading each of the viewer's corporations stands. Empty while the Corporation assets feature is off. */
    List<StockSource> sources(Viewer viewer);

    /** Whether a read of the viewer's corporations is running, also before any corporation is known. */
    boolean reading(Viewer viewer);

    /** Whether the viewer's account has the Corporation assets feature on. */
    boolean enabled(Viewer viewer);
}
