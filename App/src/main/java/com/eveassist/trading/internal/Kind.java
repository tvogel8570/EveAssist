package com.eveassist.trading.internal;

import java.time.Duration;

/** The four things collected, with the name {@code character_fetch} knows each by and how far back ESI keeps it. */
public enum Kind {
    ORDERS("MARKET_ORDERS", null),
    HISTORY("MARKET_ORDER_HISTORY", Duration.ofDays(90)),
    TRANSACTIONS("WALLET_TRANSACTIONS", null),
    JOURNAL("WALLET_JOURNAL", Duration.ofDays(30));

    private final String stored;
    private final Duration kept;

    Kind(String stored, Duration kept) {
        this.stored = stored;
        this.kept = kept;
    }

    public String stored() {
        return stored;
    }

    /** How long ESI keeps this, where a longer absence loses data; null where ESI states no limit. */
    public Duration kept() {
        return kept;
    }
}
