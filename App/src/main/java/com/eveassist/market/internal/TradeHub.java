package com.eveassist.market.internal;

/**
 * A place prices are taken from: a station, and the region whose order book holds its orders.
 */
public record TradeHub(int regionId, long stationId) {

    /** Jita 4-4 in The Forge, where the requirements take prices from. */
    public static final TradeHub JITA = new TradeHub(ContractPrices.THE_FORGE, 60003760L);
}
