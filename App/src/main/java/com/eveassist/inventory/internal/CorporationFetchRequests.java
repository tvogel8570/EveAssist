package com.eveassist.inventory.internal;

import com.eveassist.identity.Viewer;
import com.eveassist.inventory.CorporationFetchQueue;
import org.springframework.stereotype.Component;

/** {@link CorporationFetchQueue} by way of the background fetchers, of assets and blueprints. */
@Component
class CorporationFetchRequests implements CorporationFetchQueue {

    private final CorporationFetcher fetcher;

    private final BlueprintFetcher blueprints;

    CorporationFetchRequests(CorporationFetcher fetcher, BlueprintFetcher blueprints) {
        this.blueprints = blueprints;
        this.fetcher = fetcher;
    }

    @Override
    public void refresh(Viewer viewer, boolean rereadNames) {
        // first, so that its run is the one that reads the corporations and takes the wish to reread names
        fetcher.refresh(viewer, rereadNames);
        blueprints.refresh(viewer, rereadNames);
    }
}
