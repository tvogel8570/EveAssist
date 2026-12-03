package com.eveassist.sde;

import java.math.BigDecimal;

/** A solar system of the SDE, with its security status. */
public record SolarSystem(int id, String name, int regionId, BigDecimal security) {

    public SecurityBand band() {
        return SecurityBand.of(security);
    }
}
