package com.eveassist.inventory.internal;

import com.eveassist.identity.Viewer;
import com.eveassist.inventory.CorporationFetchQueue;
import org.springframework.stereotype.Component;

/** {@link CorporationFetchQueue} by way of the background fetcher. */
@Component
class CorporationFetchRequests implements CorporationFetchQueue {

    private final CorporationFetcher fetcher;

    CorporationFetchRequests(CorporationFetcher fetcher) {
        this.fetcher = fetcher;
    }

    @Override
    public void refresh(Viewer viewer, boolean rereadNames) {
        fetcher.refresh(viewer, rereadNames);
    }
}
