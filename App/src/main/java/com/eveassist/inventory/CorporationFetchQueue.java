package com.eveassist.inventory;

import com.eveassist.identity.Viewer;

/** Asks for the account's corporation assets to be read again. Only what starts a fetch may use it. */
public interface CorporationFetchQueue {

    /**
     * Queues a read and returns at once. ESI's cache times decide whether ESI is asked. With {@code rereadNames}
     * container names are asked for again even when the asset list is unchanged.
     */
    void refresh(Viewer viewer, boolean rereadNames);
}
