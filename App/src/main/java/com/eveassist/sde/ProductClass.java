package com.eveassist.sde;

/** The kinds of product that industry treats differently from the rest. */
public enum ProductClass {
    /** A ship of a capital class, freighters, jump freighters and the capital industrial ship among them. */
    CAPITAL_SHIP,
    /** A capital construction component, of either tech level. */
    CAPITAL_PART,
    /** An Upwell structure or another item of the structure category, not a module or a rig for one. */
    STRUCTURE,
    /** A Polarized weapon: Tech II, its blueprint cannot be invented and is found only in Sleeper Caches. */
    POLARIZED_WEAPON,
    OTHER
}
