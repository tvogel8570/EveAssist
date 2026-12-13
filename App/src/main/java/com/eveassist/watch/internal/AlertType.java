package com.eveassist.watch.internal;

import java.util.Arrays;
import java.util.Optional;

/** The notification types a rule can match, with ESI's own names. No other type is in scope (decided 2026-12-13). */
public enum AlertType {

    POCO_ATTACKED("OrbitalAttacked"),
    POCO_REINFORCED("OrbitalReinforced"),
    STRUCTURE_UNDER_ATTACK("StructureUnderAttack"),
    STRUCTURE_LOST_SHIELDS("StructureLostShields"),
    STRUCTURE_LOST_ARMOR("StructureLostArmor"),
    STRUCTURE_DESTROYED("StructureDestroyed"),
    STRUCTURE_FUEL("StructureFuelAlert"),
    STARBASE_ATTACKED("TowerAlertMsg"),
    STARBASE_FUEL("TowerResourceAlertMsg");

    private final String esiName;

    AlertType(String esiName) {
        this.esiName = esiName;
    }

    public String esiName() {
        return esiName;
    }

    public static Optional<AlertType> ofEsi(String name) {
        return Arrays.stream(values()).filter(type -> type.esiName.equals(name)).findFirst();
    }
}
